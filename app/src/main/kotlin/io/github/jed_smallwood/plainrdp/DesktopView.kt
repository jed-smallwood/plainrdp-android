package io.github.jed_smallwood.plainrdp

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.InputType
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.PointerIcon
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager

/** Draws the remote desktop, and passes touch, mouse and keys on to it. */
class DesktopView(context: Context) : View(context) {
    var desktop: Bitmap? = null
        set(value) {
            if (field !== value) {
                field = value
                if (value != null) viewport.setDesktop(value.width, value.height)
                invalidate()
            }
        }

    var input: RemoteInput? = null

    /** What a mouse or trackpad's pointer looks like. Null is the usual arrow. */
    var pointer: PointerShape? = null
        set(shape) {
            if (field === shape) return
            field = shape
            pointerIcon = when {
                shape == null -> null
                shape.picture == null -> PointerIcon.getSystemIcon(context, PointerIcon.TYPE_NULL)
                else -> PointerIcon.create(shape.picture, shape.x.toFloat(), shape.y.toFloat())
            }
        }

    /** Called with the view's size, first and whenever it changes. */
    var onResize: ((width: Int, height: Int) -> Unit)? = null

    /** Called when the user touches or clicks the desktop. */
    var onTouch: (() -> Unit)? = null

    private val viewport = Viewport()
    private val touch = TouchInput(this, viewport) { input }
    private val mouse = MouseInput(viewport, touch) { input }

    /** Where the user last touched: what the keyboard mustn't cover. */
    private var touchedY = 0

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val target = RectF()

    init {
        setBackgroundColor(Color.BLACK)
        keepScreenOn = true
        isFocusable = true
        isFocusableInTouchMode = true
        defaultFocusHighlightEnabled = false
    }

    /** How much of the bottom the on-screen keyboard and key bar cover. */
    fun setCover(height: Int) {
        viewport.setCover(height, touchedY)
        invalidate()
    }

    fun showKeyboard() {
        requestFocus()
        context.getSystemService(InputMethodManager::class.java).showSoftInput(this, 0)
    }

    fun hideKeyboard() {
        context.getSystemService(InputMethodManager::class.java)
            .hideSoftInputFromWindow(windowToken, 0)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        requestFocus()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) input?.releaseAll()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        viewport.setView(w, h)
        if (w > 0 && h > 0) onResize?.invoke(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        val bitmap = desktop ?: return
        target.set(viewport.left, viewport.top, viewport.right, viewport.bottom)
        canvas.drawBitmap(bitmap, null, target, paint)
    }

    // The remote desktop's own controls are what's clicked, not this view.
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        touchedY = viewport.desktopY(event.y)
        if (event.actionMasked == MotionEvent.ACTION_DOWN) onTouch?.invoke()
        if (event.isFromSource(InputDevice.SOURCE_MOUSE)) mouse.onMotion(event)
        else touch.onTouch(event)
        return true
    }

    override fun onHoverEvent(event: MotionEvent): Boolean = onGenericMotionEvent(event)

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_MOUSE)) return super.onGenericMotionEvent(event)
        mouse.onMotion(event)
        return true
    }

    // The on-screen keyboard sees keys first and can swallow some, such as the
    // release of Backspace. Take them before it does.
    override fun onKeyPreIme(keyCode: Int, event: KeyEvent): Boolean =
        onKey(event) || super.onKeyPreIme(keyCode, event)

    // Only keys that the on-screen keyboard sends itself get this far.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean =
        onKey(event) || super.onKeyDown(keyCode, event)

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
        onKey(event) || super.onKeyUp(keyCode, event)

    private fun onKey(event: KeyEvent): Boolean {
        val input = input ?: return false
        if (event.isFromSource(InputDevice.SOURCE_MOUSE)) {
            // A mouse's side buttons come as keys.
            val button = when (event.keyCode) {
                KeyEvent.KEYCODE_BACK -> MouseButton.Back
                KeyEvent.KEYCODE_FORWARD -> MouseButton.Forward
                else -> return true
            }
            input.button(button, event.action == KeyEvent.ACTION_DOWN)
            return true
        }
        val code = remoteKey(event) ?: return false
        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                val fromKeyboard = event.scanCode != 0
                if (fromKeyboard && event.keyCode !in LOCK_KEYS) {
                    input.setLocks(event.isCapsLockOn, event.isNumLockOn, event.isScrollLockOn)
                }
                input.keyDown(code, event.repeatCount > 0)
            }
            KeyEvent.ACTION_UP -> input.keyUp(code)
            else -> return false
        }
        return true
    }

    /** Back, volume and the like stay with the tablet. */
    private fun remoteKey(event: KeyEvent): Int? =
        if (event.isSystem && event.keyCode != KeyEvent.KEYCODE_MENU) null
        else evdevCode(event.scanCode, event.keyCode)

    override fun onCheckIsTextEditor() = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        // Suggestions would rewrite text that's already in the session. This
        // is the type that every keyboard leaves them out for.
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        outAttrs.imeOptions = EditorInfo.IME_ACTION_NONE or EditorInfo.IME_FLAG_NO_FULLSCREEN or
            EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        return TypingConnection(this) { input }
    }

    private companion object {
        val LOCK_KEYS = setOf(
            KeyEvent.KEYCODE_CAPS_LOCK, KeyEvent.KEYCODE_NUM_LOCK, KeyEvent.KEYCODE_SCROLL_LOCK,
        )
    }
}
