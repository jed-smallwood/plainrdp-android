/*
 * Connects Native.kt to session.c. Text crosses as UTF-8 byte arrays: JNI's
 * own strings use a modified UTF-8 that can't carry everything a password or
 * a server's certificate may hold.
 */

#include "session.h"

#include <pthread.h>
#include <stdlib.h>
#include <string.h>

#include <android/bitmap.h>
#include <jni.h>

typedef struct
{
	PrContext* pc;
	jobject events; /* NativeEvents */
	pthread_mutex_t lock; /* the bitmap */
	jobject bitmap;
	uint32_t width, height;
} Session;

static JavaVM* g_vm;
static pthread_key_t g_attached;
static jclass g_bytes;
static jmethodID g_on_surface, g_on_frame, g_on_connected, g_on_certificate, g_on_sign_in,
    g_on_retry, g_on_pointer, g_on_copied, g_on_copied_picture, g_on_paste, g_on_paste_picture;

static void detach(void* attached)
{
	(void)attached;
	(*g_vm)->DetachCurrentThread(g_vm);
}

/* FreeRDP's own threads are attached when they first call in, and detached
 * when they end. */
static JNIEnv* get_env(void)
{
	JNIEnv* env = NULL;
	if ((*g_vm)->GetEnv(g_vm, (void**)&env, JNI_VERSION_1_6) == JNI_OK)
		return env;
	if ((*g_vm)->AttachCurrentThreadAsDaemon(g_vm, &env, NULL) != JNI_OK)
		return NULL;
	pthread_setspecific(g_attached, env);
	return env;
}

static jbyteArray to_bytes(JNIEnv* env, const char* s)
{
	const jsize len = (jsize)strlen(s);
	jbyteArray out = (*env)->NewByteArray(env, len);
	if (out)
		(*env)->SetByteArrayRegion(env, out, 0, len, (const jbyte*)s);
	return out;
}

/* Copies an array into buf as a C string. False if it doesn't fit. */
static int from_bytes(JNIEnv* env, jbyteArray in, char* buf, size_t size)
{
	const jsize len = in ? (*env)->GetArrayLength(env, in) : 0;
	if ((size_t)len >= size)
		return 0;
	if (len > 0)
		(*env)->GetByteArrayRegion(env, in, 0, len, (jbyte*)buf);
	buf[len] = '\0';
	return 1;
}

/* Kotlin's callbacks shouldn't throw; if one does, log it and carry on. */
static int threw(JNIEnv* env)
{
	if (!(*env)->ExceptionCheck(env))
		return 0;
	(*env)->ExceptionDescribe(env);
	(*env)->ExceptionClear(env);
	return 1;
}

static int32_t clamp(int64_t v, int64_t max)
{
	return (int32_t)(v < 0 ? 0 : v > max ? max : v);
}

static void on_frame(void* user, const uint8_t* data, uint32_t width, uint32_t height,
                     uint32_t stride, int32_t x, int32_t y, int32_t w, int32_t h)
{
	Session* s = user;
	JNIEnv* env = get_env();
	if (!env || width == 0 || height == 0)
		return;
	pthread_mutex_lock(&s->lock);
	if (!s->bitmap || s->width != width || s->height != height)
	{
		if (s->bitmap)
			(*env)->DeleteGlobalRef(env, s->bitmap);
		s->bitmap = NULL;
		jobject bitmap =
		    (*env)->CallObjectMethod(env, s->events, g_on_surface, (jint)width, (jint)height);
		if (!threw(env) && bitmap)
		{
			s->bitmap = (*env)->NewGlobalRef(env, bitmap);
			s->width = width;
			s->height = height;
		}
		(*env)->DeleteLocalRef(env, bitmap);
		x = y = 0;
		w = (int32_t)width;
		h = (int32_t)height;
	}
	const int32_t x0 = clamp(x, width), x1 = clamp((int64_t)x + w, width);
	const int32_t y0 = clamp(y, height), y1 = clamp((int64_t)y + h, height);
	AndroidBitmapInfo info;
	void* pixels = NULL;
	int copied = 0;
	if (s->bitmap && x1 > x0 && y1 > y0 &&
	    AndroidBitmap_getInfo(env, s->bitmap, &info) == ANDROID_BITMAP_RESULT_SUCCESS &&
	    info.width == width && info.height == height &&
	    info.format == ANDROID_BITMAP_FORMAT_RGBA_8888 &&
	    AndroidBitmap_lockPixels(env, s->bitmap, &pixels) == ANDROID_BITMAP_RESULT_SUCCESS)
	{
		for (int32_t row = y0; row < y1; row++)
			memcpy((uint8_t*)pixels + (size_t)row * info.stride + (size_t)x0 * 4,
			       data + (size_t)row * stride + (size_t)x0 * 4, (size_t)(x1 - x0) * 4);
		AndroidBitmap_unlockPixels(env, s->bitmap);
		copied = 1;
	}
	pthread_mutex_unlock(&s->lock);
	if (copied)
	{
		(*env)->CallVoidMethod(env, s->events, g_on_frame);
		(void)threw(env);
	}
}

static void on_connected(void* user)
{
	Session* s = user;
	JNIEnv* env = get_env();
	if (!env)
		return;
	(*env)->CallVoidMethod(env, s->events, g_on_connected);
	(void)threw(env);
}

static int on_retry(void* user, int first)
{
	Session* s = user;
	JNIEnv* env = get_env();
	if (!env)
		return 0;
	const jboolean again =
	    (*env)->CallBooleanMethod(env, s->events, g_on_retry, (jboolean)(first != 0));
	return !threw(env) && again;
}

static void on_pointer(void* user, const uint8_t* pixels, uint32_t width, uint32_t height,
                       uint32_t x, uint32_t y)
{
	Session* s = user;
	JNIEnv* env = get_env();
	if (!env || width > 1024 || height > 1024)
		return;
	jintArray shape = NULL;
	if (pixels)
	{
		const jsize size = (jsize)(width * height);
		shape = (*env)->NewIntArray(env, size);
		if (threw(env) || !shape)
			return;
		/* BGRA bytes are Android's colour numbers. */
		(*env)->SetIntArrayRegion(env, shape, 0, size, (const jint*)(const void*)pixels);
	}
	(*env)->CallVoidMethod(env, s->events, g_on_pointer, shape, (jint)width, (jint)height, (jint)x,
	                       (jint)y);
	(void)threw(env);
	(*env)->DeleteLocalRef(env, shape);
}

static uint32_t on_verify_cert(void* user, const char* host, uint16_t port,
                               const char* common_name, const char* issuer,
                               const char* fingerprint, int changed, const char* old_fingerprint,
                               uint32_t flags)
{
	Session* s = user;
	JNIEnv* env = get_env();
	if (!env || (*env)->PushLocalFrame(env, 8) != 0)
		return 0;
	jint answer = (*env)->CallIntMethod(
	    env, s->events, g_on_certificate, to_bytes(env, host), (jint)port,
	    to_bytes(env, common_name), to_bytes(env, issuer), to_bytes(env, fingerprint),
	    (jboolean)(changed != 0), to_bytes(env, old_fingerprint), (jint)flags);
	if (threw(env))
		answer = 0;
	(*env)->PopLocalFrame(env, NULL);
	return answer == 1 || answer == 2 ? (uint32_t)answer : 0;
}

static int on_authenticate(void* user, const char* username, const char* domain, char* user_out,
                           size_t user_len, char* pass_out, size_t pass_len, char* domain_out,
                           size_t domain_len)
{
	Session* s = user;
	JNIEnv* env = get_env();
	if (!env || (*env)->PushLocalFrame(env, 8) != 0)
		return 0;
	int ok = 0;
	jobjectArray reply = (*env)->CallObjectMethod(env, s->events, g_on_sign_in,
	                                              to_bytes(env, username), to_bytes(env, domain));
	if (!threw(env) && reply && (*env)->GetArrayLength(env, reply) == 3)
		ok = from_bytes(env, (*env)->GetObjectArrayElement(env, reply, 0), user_out, user_len) &&
		     from_bytes(env, (*env)->GetObjectArrayElement(env, reply, 1), pass_out, pass_len) &&
		     from_bytes(env, (*env)->GetObjectArrayElement(env, reply, 2), domain_out, domain_len);
	(*env)->PopLocalFrame(env, NULL);
	return ok;
}

static void on_copied(void* user, PrClip kind, const void* data, size_t size)
{
	Session* s = user;
	JNIEnv* env = get_env();
	if (!env || size > INT32_MAX)
		return;
	if (kind == PR_CLIP_TEXT)
	{
		jcharArray text = (*env)->NewCharArray(env, (jsize)(size / 2));
		if (!threw(env) && text)
		{
			(*env)->SetCharArrayRegion(env, text, 0, (jsize)(size / 2), data);
			(*env)->CallVoidMethod(env, s->events, g_on_copied, text);
			(void)threw(env);
		}
		(*env)->DeleteLocalRef(env, text);
		return;
	}
	jbyteArray picture = (*env)->NewByteArray(env, (jsize)size);
	if (!threw(env) && picture)
	{
		(*env)->SetByteArrayRegion(env, picture, 0, (jsize)size, data);
		(*env)->CallVoidMethod(env, s->events, g_on_copied_picture, picture,
		                       (jboolean)(kind == PR_CLIP_DIB));
		(void)threw(env);
	}
	(*env)->DeleteLocalRef(env, picture);
}

static void* on_paste(void* user, PrClip kind, size_t* size)
{
	Session* s = user;
	JNIEnv* env = get_env();
	if (!env)
		return NULL;
	jobject pasted = kind == PR_CLIP_TEXT
	                     ? (*env)->CallObjectMethod(env, s->events, g_on_paste)
	                     : (*env)->CallObjectMethod(env, s->events, g_on_paste_picture,
	                                                (jboolean)(kind == PR_CLIP_DIB));
	if (threw(env) || !pasted)
		return NULL;
	const jsize n = kind == PR_CLIP_TEXT ? (*env)->GetStringLength(env, pasted)
	                                     : (*env)->GetArrayLength(env, pasted);
	*size = (size_t)n * (kind == PR_CLIP_TEXT ? sizeof(jchar) : 1);
	void* out = malloc(*size + 1);
	if (out && kind == PR_CLIP_TEXT)
		(*env)->GetStringRegion(env, pasted, 0, n, out);
	else if (out)
		(*env)->GetByteArrayRegion(env, pasted, 0, n, out);
	(*env)->DeleteLocalRef(env, pasted);
	return out;
}

static void native_set_home(JNIEnv* env, jclass cls, jbyteArray dir)
{
	(void)cls;
	char buf[1024];
	/* FreeRDP keeps the certificates it's told to remember under HOME. */
	if (from_bytes(env, dir, buf, sizeof(buf)))
		setenv("HOME", buf, 1);
}

static jlong native_create(JNIEnv* env, jclass cls, jobjectArray args, jboolean video,
                           jobject events)
{
	(void)cls;
	const jsize n = (*env)->GetArrayLength(env, args);
	Session* s = calloc(1, sizeof(Session));
	char** argv = calloc((size_t)n + 1, sizeof(char*));
	int ok = s && argv;
	if (ok)
		ok = (argv[0] = strdup("plainrdp")) != NULL;
	for (jsize i = 0; ok && i < n; i++)
	{
		jbyteArray arg = (*env)->GetObjectArrayElement(env, args, i);
		const size_t size = (size_t)(*env)->GetArrayLength(env, arg) + 1;
		argv[i + 1] = malloc(size);
		ok = argv[i + 1] && from_bytes(env, arg, argv[i + 1], size);
		(*env)->DeleteLocalRef(env, arg);
	}
	if (ok)
	{
		pthread_mutex_init(&s->lock, NULL);
		s->events = (*env)->NewGlobalRef(env, events);
		const PrCallbacks cb = { .user = s,
			                     .frame = on_frame,
			                     .verify_cert = on_verify_cert,
			                     .authenticate = on_authenticate,
			                     .connected = on_connected,
			                     .retry = on_retry,
			                     .pointer = on_pointer,
			                     .copied = on_copied,
			                     .paste = on_paste };
		s->pc = pr_new((int)n + 1, argv, video, &cb);
		if (!s->pc)
		{
			(*env)->DeleteGlobalRef(env, s->events);
			pthread_mutex_destroy(&s->lock);
			ok = 0;
		}
	}
	for (jsize i = 0; argv && i <= n; i++)
		free(argv[i]);
	free(argv);
	if (!ok)
	{
		free(s);
		return 0;
	}
	return (jlong)(intptr_t)s;
}

static jobjectArray native_run(JNIEnv* env, jclass cls, jlong handle)
{
	(void)cls;
	Session* s = (Session*)(intptr_t)handle;
	const uint32_t error = pr_run(s->pc);
	const uint32_t info = pr_error_info(s->pc);
	jobjectArray out = (*env)->NewObjectArray(env, 2, g_bytes, NULL);
	if (!out)
		return NULL;
	const char* name = error ? pr_error_name(error) : "";
	(*env)->SetObjectArrayElement(env, out, 0,
	                              to_bytes(env, error && !*name ? "UNKNOWN_ERROR" : name));
	(*env)->SetObjectArrayElement(env, out, 1, to_bytes(env, info ? pr_error_info_name(info) : ""));
	return out;
}

static void native_stop(JNIEnv* env, jclass cls, jlong handle)
{
	(void)env;
	(void)cls;
	pr_stop(((Session*)(intptr_t)handle)->pc);
}

static void native_resize(JNIEnv* env, jclass cls, jlong handle, jint width, jint height,
                          jint scale)
{
	(void)env;
	(void)cls;
	pr_resize(((Session*)(intptr_t)handle)->pc, (uint32_t)width, (uint32_t)height,
	          (uint32_t)scale);
}

static void native_key(JNIEnv* env, jclass cls, jlong handle, jboolean down, jboolean repeat,
                       jint evdev)
{
	(void)env;
	(void)cls;
	pr_key(((Session*)(intptr_t)handle)->pc, down, repeat, (uint32_t)evdev);
}

static void native_text(JNIEnv* env, jclass cls, jlong handle, jcharArray text)
{
	(void)cls;
	const jsize len = (*env)->GetArrayLength(env, text);
	jchar* chars = (*env)->GetCharArrayElements(env, text, NULL);
	if (!chars)
		return;
	pr_text(((Session*)(intptr_t)handle)->pc, chars, (size_t)len);
	(*env)->ReleaseCharArrayElements(env, text, chars, JNI_ABORT);
}

static jboolean native_can_type(JNIEnv* env, jclass cls, jlong handle, jcharArray text)
{
	(void)cls;
	const jsize len = (*env)->GetArrayLength(env, text);
	jchar* chars = (*env)->GetCharArrayElements(env, text, NULL);
	if (!chars)
		return JNI_FALSE;
	const int can = pr_can_type(((Session*)(intptr_t)handle)->pc, chars, (size_t)len);
	(*env)->ReleaseCharArrayElements(env, text, chars, JNI_ABORT);
	return can ? JNI_TRUE : JNI_FALSE;
}

static void native_mouse(JNIEnv* env, jclass cls, jlong handle, jboolean ext, jint flags, jint x,
                         jint y)
{
	(void)env;
	(void)cls;
	PrContext* pc = ((Session*)(intptr_t)handle)->pc;
	(ext ? pr_mouse_ext : pr_mouse)(pc, (uint16_t)flags, (uint16_t)x, (uint16_t)y);
}

static void native_offer_clip(JNIEnv* env, jclass cls, jlong handle, jboolean has_text,
                              jboolean has_picture)
{
	(void)env;
	(void)cls;
	pr_offer_clip(((Session*)(intptr_t)handle)->pc, has_text, has_picture);
}

static void native_locks(JNIEnv* env, jclass cls, jlong handle, jint flags)
{
	(void)env;
	(void)cls;
	pr_locks(((Session*)(intptr_t)handle)->pc, (uint32_t)flags);
}

static void native_free(JNIEnv* env, jclass cls, jlong handle)
{
	(void)cls;
	Session* s = (Session*)(intptr_t)handle;
	pr_free(s->pc);
	if (s->bitmap)
		(*env)->DeleteGlobalRef(env, s->bitmap);
	(*env)->DeleteGlobalRef(env, s->events);
	pthread_mutex_destroy(&s->lock);
	free(s);
}

/* WinPR's own JNI_OnLoad, renamed by build-deps.sh. It keeps the VM for
 * text conversion and the time zone. */
extern jint winpr_JNI_OnLoad(JavaVM* vm, void* reserved);

#define PKG "io/github/jed_smallwood/plainrdp/"

JNIEXPORT jint JNI_OnLoad(JavaVM* vm, void* reserved)
{
	(void)reserved;
	JNIEnv* env = NULL;
	g_vm = vm;
	if (winpr_JNI_OnLoad(vm, NULL) < 0 ||
	    (*vm)->GetEnv(vm, (void**)&env, JNI_VERSION_1_6) != JNI_OK ||
	    pthread_key_create(&g_attached, detach) != 0)
		return JNI_ERR;

	jclass bytes = (*env)->FindClass(env, "[B");
	jclass native = (*env)->FindClass(env, PKG "Native");
	jclass events = native ? (*env)->FindClass(env, PKG "NativeEvents") : NULL;
	if (!bytes || !events)
		return JNI_ERR;
	g_bytes = (*env)->NewGlobalRef(env, bytes);
	g_on_surface =
	    (*env)->GetMethodID(env, events, "onSurface", "(II)Landroid/graphics/Bitmap;");
	g_on_frame = g_on_surface ? (*env)->GetMethodID(env, events, "onFrame", "()V") : NULL;
	g_on_connected = g_on_frame ? (*env)->GetMethodID(env, events, "onConnected", "()V") : NULL;
	g_on_certificate = g_on_connected ? (*env)->GetMethodID(env, events, "onCertificate",
	                                                        "([BI[B[B[BZ[BI)I")
	                                  : NULL;
	g_on_sign_in =
	    g_on_certificate ? (*env)->GetMethodID(env, events, "onSignIn", "([B[B)[[B") : NULL;
	g_on_retry = g_on_sign_in ? (*env)->GetMethodID(env, events, "onRetry", "(Z)Z") : NULL;
	g_on_pointer = g_on_retry ? (*env)->GetMethodID(env, events, "onPointer", "([IIIII)V") : NULL;
	g_on_copied = g_on_pointer ? (*env)->GetMethodID(env, events, "onCopied", "([C)V") : NULL;
	g_on_copied_picture =
	    g_on_copied ? (*env)->GetMethodID(env, events, "onCopiedPicture", "([BZ)V") : NULL;
	g_on_paste = g_on_copied_picture
	                 ? (*env)->GetMethodID(env, events, "onPaste", "()Ljava/lang/String;")
	                 : NULL;
	g_on_paste_picture =
	    g_on_paste ? (*env)->GetMethodID(env, events, "onPastePicture", "(Z)[B") : NULL;
	if (!g_on_paste_picture)
		return JNI_ERR;

	const JNINativeMethod methods[] = {
		{ "setHome", "([B)V", (void*)native_set_home },
		{ "create", "([[BZL" PKG "NativeEvents;)J", (void*)native_create },
		{ "run", "(J)[[B", (void*)native_run },
		{ "stop", "(J)V", (void*)native_stop },
		{ "resize", "(JIII)V", (void*)native_resize },
		{ "key", "(JZZI)V", (void*)native_key },
		{ "text", "(J[C)V", (void*)native_text },
		{ "canType", "(J[C)Z", (void*)native_can_type },
		{ "mouse", "(JZIII)V", (void*)native_mouse },
		{ "offerClip", "(JZZ)V", (void*)native_offer_clip },
		{ "locks", "(JI)V", (void*)native_locks },
		{ "free", "(J)V", (void*)native_free },
	};
	if ((*env)->RegisterNatives(env, native, methods, sizeof(methods) / sizeof(methods[0])) !=
	    JNI_OK)
		return JNI_ERR;
	return JNI_VERSION_1_6;
}
