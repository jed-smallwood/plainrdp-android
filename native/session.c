/*
 * The FreeRDP side of a session: connects, runs the event loop, renders with
 * FreeRDP's GDI into an RGBX framebuffer, and reports frames and prompts
 * through PrCallbacks.
 */

#include "session.h"

#include <math.h>
#include <stdatomic.h>
#include <stdbool.h>
#include <stdlib.h>
#include <string.h>

#include <android/log.h>

#include <freerdp/freerdp.h>
#include <freerdp/channels/channels.h>
#include <freerdp/channels/disp.h>
#include <freerdp/client.h>
#include <freerdp/client/channels.h>
#include <freerdp/client/cmdline.h>
#include <freerdp/client/disp.h>
#include <freerdp/error.h>
#include <freerdp/event.h>
#include <freerdp/gdi/gdi.h>
#include <freerdp/graphics.h>

#include <winpr/crt.h>
#include <winpr/string.h>
#include <winpr/synch.h>
#include <winpr/sysinfo.h>

#define LOG(...) __android_log_print(ANDROID_LOG_INFO, "plainrdp", __VA_ARGS__)

struct PrContext
{
	rdpClientContext common;
	PrCallbacks cb;
	HANDLE wake;
	atomic_bool stop;

	DispClientContext* disp;
	/* Set on the channel's thread, read on the session loop's. */
	atomic_bool disp_ready;
	atomic_bool disp_caps_new;
	UINT32 disp_max_monitors, disp_area_a, disp_area_b;
	/* The layout the app wants; written on any thread, so hold resize_lock. */
	CRITICAL_SECTION resize_lock;
	BOOL resize_lock_ready;
	BOOL resize_pending;
	UINT32 resize_w, resize_h, resize_scale;
	UINT64 layout_sent_ms; /* session loop's thread only */
};

static PrContext* pr_ctx(rdpContext* context)
{
	return (PrContext*)context;
}

/* ------------------------------------------------------------------------ */
/* Painting */

static BOOL pr_begin_paint(rdpContext* context)
{
	rdpGdi* gdi = context->gdi;
	if (gdi && gdi->primary && gdi->primary->hdc && gdi->primary->hdc->hwnd)
		gdi->primary->hdc->hwnd->invalid->null = TRUE;
	return TRUE;
}

static void pr_send_frame(PrContext* pc, INT32 x, INT32 y, INT32 w, INT32 h)
{
	rdpGdi* gdi = pc->common.context.gdi;
	if (!gdi || !gdi->primary_buffer)
		return;
	pc->cb.frame(pc->cb.user, gdi->primary_buffer, (uint32_t)gdi->width, (uint32_t)gdi->height,
	             gdi->stride, x, y, w, h);
}

static BOOL pr_end_paint(rdpContext* context)
{
	rdpGdi* gdi = context->gdi;
	if (!gdi || !gdi->primary || !gdi->primary->hdc || !gdi->primary->hdc->hwnd)
		return TRUE;
	HGDI_WND hwnd = gdi->primary->hdc->hwnd;
	if (hwnd->invalid->null)
		return TRUE;
	pr_send_frame(pr_ctx(context), hwnd->invalid->x, hwnd->invalid->y, hwnd->invalid->w,
	              hwnd->invalid->h);
	hwnd->invalid->null = TRUE;
	hwnd->ninvalid = 0;
	return TRUE;
}

static BOOL pr_desktop_resize(rdpContext* context)
{
	rdpSettings* settings = context->settings;
	UINT32 w = freerdp_settings_get_uint32(settings, FreeRDP_DesktopWidth);
	UINT32 h = freerdp_settings_get_uint32(settings, FreeRDP_DesktopHeight);
	if (!gdi_resize(context->gdi, w, h))
		return FALSE;
	pr_send_frame(pr_ctx(context), 0, 0, (INT32)w, (INT32)h);
	return TRUE;
}

/* ------------------------------------------------------------------------ */
/* Pointer: shapes aren't shown yet, but FreeRDP calls these */

static BOOL pr_pointer_new(rdpContext* context, rdpPointer* pointer)
{
	WINPR_UNUSED(context);
	WINPR_UNUSED(pointer);
	return TRUE;
}

static void pr_pointer_free(rdpContext* context, rdpPointer* pointer)
{
	WINPR_UNUSED(context);
	WINPR_UNUSED(pointer);
}

static BOOL pr_pointer_set(rdpContext* context, rdpPointer* pointer)
{
	WINPR_UNUSED(context);
	WINPR_UNUSED(pointer);
	return TRUE;
}

static BOOL pr_pointer_set_simple(rdpContext* context)
{
	WINPR_UNUSED(context);
	return TRUE;
}

static BOOL pr_pointer_set_position(rdpContext* context, UINT32 x, UINT32 y)
{
	WINPR_UNUSED(context);
	WINPR_UNUSED(x);
	WINPR_UNUSED(y);
	return TRUE;
}

/* ------------------------------------------------------------------------ */
/* Display control (resizing the remote desktop to fit the screen) */

/* Servers drop a layout that comes too soon after the previous one (FreeRDP's
 * own clients wait 500 ms too). */
#define PR_LAYOUT_MIN_DELAY_MS 500

/* Sends the wanted layout if one is due. Runs only on the session loop's
 * thread. Returns how long to wait before calling again (INFINITE: nothing
 * is waiting). */
static DWORD pr_service_layout(PrContext* pc)
{
	EnterCriticalSection(&pc->resize_lock);
	if (atomic_exchange(&pc->disp_caps_new, false))
	{
		/* A new server instance: after a redirection (GNOME hands over from
		 * the login screen to the user's session) or a reconnect. It doesn't
		 * know the layout sent before, so send it again; and Windows ignores
		 * a layout sent right after the caps, so count them as a send. */
		LOG("display control ready (up to %u monitors, area %ux%u)", pc->disp_max_monitors,
		    pc->disp_area_a, pc->disp_area_b);
		pc->layout_sent_ms = GetTickCount64();
		if (pc->resize_w)
			pc->resize_pending = TRUE;
	}
	const UINT64 now = GetTickCount64();
	const UINT64 due = pc->layout_sent_ms + PR_LAYOUT_MIN_DELAY_MS;
	const BOOL wanted = pc->disp && atomic_load(&pc->disp_ready) && pc->resize_pending;
	UINT32 w = pc->resize_w & ~1u; /* must be even */
	UINT32 h = pc->resize_h;
	const UINT32 scale = pc->resize_scale;
	if (wanted && now >= due)
		pc->resize_pending = FALSE;
	LeaveCriticalSection(&pc->resize_lock);
	if (!wanted)
		return INFINITE;
	if (now < due)
		return (DWORD)(due - now);

	/* Keep within the area the server says it supports, or it ignores us. */
	const UINT64 max_area = (UINT64)pc->disp_area_a * pc->disp_area_b *
	                        (pc->disp_max_monitors ? pc->disp_max_monitors : 1);
	if (max_area && (UINT64)w * h > max_area)
	{
		const double f = sqrt((double)max_area / ((double)w * h));
		w = (UINT32)(w * f) & ~1u;
		h = (UINT32)(h * f);
	}

	DISPLAY_CONTROL_MONITOR_LAYOUT layout = { 0 };
	layout.Flags = DISPLAY_CONTROL_MONITOR_PRIMARY;
	layout.Width = w;
	layout.Height = h;
	layout.Orientation = ORIENTATION_LANDSCAPE;
	layout.DesktopScaleFactor = scale;
	layout.DeviceScaleFactor = scale > 100 ? 180 : 100;
	pc->layout_sent_ms = now;
	const UINT rc = pc->disp->SendMonitorLayout(pc->disp, 1, &layout);
	LOG("monitor layout %ux%u at %u%%: %s", w, h, scale, rc == CHANNEL_RC_OK ? "sent" : "failed");
	return INFINITE;
}

/* Runs on the channel's thread: record the caps and let the loop act. */
static UINT pr_disp_caps(DispClientContext* disp, UINT32 max_monitors, UINT32 a, UINT32 b)
{
	PrContext* pc = (PrContext*)disp->custom;
	pc->disp_max_monitors = max_monitors;
	pc->disp_area_a = a;
	pc->disp_area_b = b;
	atomic_store(&pc->disp_ready, true);
	atomic_store(&pc->disp_caps_new, true);
	(void)SetEvent(pc->wake);
	return CHANNEL_RC_OK;
}

/* ------------------------------------------------------------------------ */
/* Channels */

static void pr_on_channel_connected(void* context, const ChannelConnectedEventArgs* e)
{
	PrContext* pc = (PrContext*)context;
	if (strcmp(e->name, DISP_DVC_CHANNEL_NAME) == 0)
	{
		pc->disp = (DispClientContext*)e->pInterface;
		pc->disp->custom = pc;
		pc->disp->DisplayControlCaps = pr_disp_caps;
	}
	else
		freerdp_client_OnChannelConnectedEventHandler(context, e);
}

static void pr_on_channel_disconnected(void* context, const ChannelDisconnectedEventArgs* e)
{
	PrContext* pc = (PrContext*)context;
	if (strcmp(e->name, DISP_DVC_CHANNEL_NAME) == 0)
	{
		pc->disp = NULL;
		atomic_store(&pc->disp_ready, false);
	}
	else
		freerdp_client_OnChannelDisconnectedEventHandler(context, e);
}

/* ------------------------------------------------------------------------ */
/* Connection callbacks */

static BOOL pr_pre_connect(freerdp* instance)
{
	rdpContext* context = instance->context;
	rdpSettings* settings = context->settings;
	if (!freerdp_settings_set_uint32(settings, FreeRDP_OsMajorType, OSMAJORTYPE_ANDROID))
		return FALSE;
	if (!freerdp_settings_set_uint32(settings, FreeRDP_OsMinorType, OSMINORTYPE_UNSPECIFIED))
		return FALSE;
	if (PubSub_SubscribeChannelConnected(context->pubSub, pr_on_channel_connected) < 0)
		return FALSE;
	if (PubSub_SubscribeChannelDisconnected(context->pubSub, pr_on_channel_disconnected) < 0)
		return FALSE;
	return TRUE;
}

static BOOL pr_post_connect(freerdp* instance)
{
	rdpContext* context = instance->context;
	/* The same layout as an Android ARGB_8888 bitmap. */
	if (!gdi_init(instance, PIXEL_FORMAT_RGBX32))
		return FALSE;

	rdpPointer pointer = { 0 };
	pointer.size = sizeof(rdpPointer);
	pointer.New = pr_pointer_new;
	pointer.Free = pr_pointer_free;
	pointer.Set = pr_pointer_set;
	pointer.SetNull = pr_pointer_set_simple;
	pointer.SetDefault = pr_pointer_set_simple;
	pointer.SetPosition = pr_pointer_set_position;
	graphics_register_pointer(context->graphics, &pointer);

	context->update->BeginPaint = pr_begin_paint;
	context->update->EndPaint = pr_end_paint;
	context->update->DesktopResize = pr_desktop_resize;

	PrContext* pc = pr_ctx(context);
	pc->cb.connected(pc->cb.user);
	pr_send_frame(pc, 0, 0, context->gdi->width, context->gdi->height);
	return TRUE;
}

static void pr_post_disconnect(freerdp* instance)
{
	if (!instance || !instance->context)
		return;
	PubSub_UnsubscribeChannelConnected(instance->context->pubSub, pr_on_channel_connected);
	PubSub_UnsubscribeChannelDisconnected(instance->context->pubSub, pr_on_channel_disconnected);
	gdi_free(instance);
}

static const char* pr_str(const char* s)
{
	return s ? s : "";
}

static DWORD pr_verify_certificate(freerdp* instance, const char* host, UINT16 port,
                                   const char* common_name, const char* subject,
                                   const char* issuer, const char* fingerprint, DWORD flags)
{
	WINPR_UNUSED(subject);
	PrContext* pc = pr_ctx(instance->context);
	return pc->cb.verify_cert(pc->cb.user, pr_str(host), port, pr_str(common_name), pr_str(issuer),
	                          pr_str(fingerprint), 0, "", flags);
}

static DWORD pr_verify_changed_certificate(freerdp* instance, const char* host, UINT16 port,
                                           const char* common_name, const char* subject,
                                           const char* issuer, const char* new_fingerprint,
                                           const char* old_subject, const char* old_issuer,
                                           const char* old_fingerprint, DWORD flags)
{
	WINPR_UNUSED(subject);
	WINPR_UNUSED(old_subject);
	WINPR_UNUSED(old_issuer);
	PrContext* pc = pr_ctx(instance->context);
	return pc->cb.verify_cert(pc->cb.user, pr_str(host), port, pr_str(common_name), pr_str(issuer),
	                          pr_str(new_fingerprint), 1, pr_str(old_fingerprint), flags);
}

static BOOL pr_authenticate(freerdp* instance, char** username, char** password, char** domain,
                            rdp_auth_reason reason)
{
	PrContext* pc = pr_ctx(instance->context);
	/* Smart cards and security keys aren't supported here. */
	if (reason == AUTH_SMARTCARD_PIN || reason == AUTH_FIDO_PIN)
		return FALSE;
	if (*username && **username && *password && **password)
		return TRUE;

	char user_buf[512] = { 0 }, pass_buf[512] = { 0 }, dom_buf[512] = { 0 };
	if (!pc->cb.authenticate(pc->cb.user, pr_str(*username), pr_str(*domain), user_buf,
	                         sizeof(user_buf), pass_buf, sizeof(pass_buf), dom_buf,
	                         sizeof(dom_buf)))
		return FALSE;

	free(*username);
	free(*password);
	free(*domain);
	*username = _strdup(user_buf);
	*password = _strdup(pass_buf);
	*domain = _strdup(dom_buf);
	SecureZeroMemory(pass_buf, sizeof(pass_buf));
	return *username && *password && *domain;
}

static BOOL pr_client_new(freerdp* instance, rdpContext* context)
{
	WINPR_UNUSED(context);
	instance->PreConnect = pr_pre_connect;
	instance->PostConnect = pr_post_connect;
	instance->PostDisconnect = pr_post_disconnect;
	instance->VerifyCertificateEx = pr_verify_certificate;
	instance->VerifyChangedCertificateEx = pr_verify_changed_certificate;
	instance->AuthenticateEx = pr_authenticate;
	instance->LoadChannels = freerdp_client_load_channels;
	return TRUE;
}

static void pr_client_free(freerdp* instance, rdpContext* context)
{
	WINPR_UNUSED(instance);
	PrContext* pc = pr_ctx(context);
	if (!pc)
		return;
	if (pc->resize_lock_ready)
		DeleteCriticalSection(&pc->resize_lock);
	pc->resize_lock_ready = FALSE;
	if (pc->wake)
		(void)CloseHandle(pc->wake);
	pc->wake = NULL;
}

/* ------------------------------------------------------------------------ */
/* API used by jni.c */

PrContext* pr_new(int argc, char** argv, const PrCallbacks* cb)
{
	RDP_CLIENT_ENTRY_POINTS ep = { 0 };
	ep.Version = RDP_CLIENT_INTERFACE_VERSION;
	ep.Size = sizeof(RDP_CLIENT_ENTRY_POINTS_V1);
	ep.ContextSize = sizeof(PrContext);
	ep.ClientNew = pr_client_new;
	ep.ClientFree = pr_client_free;

	rdpContext* context = freerdp_client_context_new(&ep);
	if (!context)
		return NULL;
	PrContext* pc = pr_ctx(context);
	pc->cb = *cb;
	pc->wake = CreateEvent(NULL, TRUE, FALSE, NULL);
	InitializeCriticalSection(&pc->resize_lock);
	pc->resize_lock_ready = TRUE;

	int status = freerdp_client_settings_parse_command_line(context->settings, argc, argv, FALSE);
	if (status != 0 || !pc->wake)
	{
		freerdp_client_context_free(context);
		return NULL;
	}
	return pc;
}

void pr_free(PrContext* pc)
{
	if (pc)
		freerdp_client_context_free(&pc->common.context);
}

void pr_stop(PrContext* pc)
{
	atomic_store(&pc->stop, true);
	(void)freerdp_abort_connect_context(&pc->common.context);
	(void)SetEvent(pc->wake);
}

uint32_t pr_run(PrContext* pc)
{
	rdpContext* context = &pc->common.context;
	freerdp* instance = context->instance;

	if (atomic_load(&pc->stop))
		return 0;
	if (!freerdp_connect(instance))
	{
		const uint32_t error = freerdp_get_last_error(context);
		freerdp_disconnect(instance);
		if (atomic_load(&pc->stop))
			return 0;
		return error ? error : 0xFFFFFFFF;
	}

	while (!atomic_load(&pc->stop) && !freerdp_shall_disconnect_context(context))
	{
		HANDLE handles[MAXIMUM_WAIT_OBJECTS] = { 0 };
		DWORD count = freerdp_get_event_handles(context, handles, ARRAYSIZE(handles) - 1);
		if (count == 0)
			break;
		handles[count++] = pc->wake;

		/* A resize waiting for its turn sets how long we may sleep. */
		const DWORD timeout = pr_service_layout(pc);
		if (WaitForMultipleObjects(count, handles, FALSE, timeout) == WAIT_FAILED)
			break;
		if (WaitForSingleObject(pc->wake, 0) == WAIT_OBJECT_0)
			(void)ResetEvent(pc->wake);
		if (atomic_load(&pc->stop) || !freerdp_check_event_handles(context))
			break;
	}

	const uint32_t error = atomic_load(&pc->stop) ? 0 : freerdp_get_last_error(context);
	freerdp_disconnect(instance);
	return error;
}

uint32_t pr_error_info(PrContext* pc)
{
	return freerdp_error_info(pc->common.context.instance);
}

const char* pr_error_name(uint32_t code)
{
	return pr_str(freerdp_get_last_error_name(code));
}

const char* pr_error_info_name(uint32_t code)
{
	return pr_str(freerdp_get_error_info_name(code));
}

void pr_resize(PrContext* pc, uint32_t width, uint32_t height, uint32_t scale)
{
	if (width < 200 || height < 200 || width > 8192 || height > 8192)
		return;
	EnterCriticalSection(&pc->resize_lock);
	if (pc->resize_w != width || pc->resize_h != height || pc->resize_scale != scale)
	{
		pc->resize_w = width;
		pc->resize_h = height;
		pc->resize_scale = scale;
		pc->resize_pending = TRUE;
	}
	LeaveCriticalSection(&pc->resize_lock);
	(void)SetEvent(pc->wake);
}
