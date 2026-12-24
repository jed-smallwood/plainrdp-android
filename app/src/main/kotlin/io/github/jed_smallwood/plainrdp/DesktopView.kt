package io.github.jed_smallwood.plainrdp

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/** Draws the remote desktop, as large as fits. */
class DesktopView(context: Context) : View(context) {
    var desktop: Bitmap? = null
        set(value) {
            if (field !== value) {
                field = value
                invalidate()
            }
        }

    /** Called with the view's size, first and whenever it changes. */
    var onResize: ((width: Int, height: Int) -> Unit)? = null

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val target = RectF()

    init {
        setBackgroundColor(Color.BLACK)
        keepScreenOn = true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w > 0 && h > 0) onResize?.invoke(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        val bitmap = desktop ?: return
        val scale = minOf(width.toFloat() / bitmap.width, height.toFloat() / bitmap.height)
        val w = bitmap.width * scale
        val h = bitmap.height * scale
        val x = (width - w) / 2
        val y = (height - h) / 2
        target.set(x, y, x + w, y + h)
        canvas.drawBitmap(bitmap, null, target, paint)
    }
}
