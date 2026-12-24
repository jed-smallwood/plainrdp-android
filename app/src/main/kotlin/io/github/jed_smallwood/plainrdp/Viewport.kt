package io.github.jed_smallwood.plainrdp

/** Where the desktop is drawn in the view. The rest is moved into view by zooming and panning. */
class Viewport {
    private var viewWidth = 0f
    private var viewHeight = 0f
    private var desktopWidth = 0
    private var desktopHeight = 0

    /** How much of the view's bottom is under the on-screen keyboard. */
    private var cover = 0f

    /** 1 shows the whole desktop. */
    var zoom = 1f
        private set
    var left = 0f
        private set
    var top = 0f
        private set

    val scale: Float
        get() = if (desktopWidth == 0 || desktopHeight == 0) 1f
        else minOf(viewWidth / desktopWidth, viewHeight / desktopHeight) * zoom
    val right get() = left + desktopWidth * scale
    val bottom get() = top + desktopHeight * scale

    fun setView(width: Int, height: Int) {
        viewWidth = width.toFloat()
        viewHeight = height.toFloat()
        settle()
    }

    fun setDesktop(width: Int, height: Int) {
        if (width == desktopWidth && height == desktopHeight) return
        desktopWidth = width
        desktopHeight = height
        zoom = 1f
        settle()
    }

    /** Moves the desktop up if needed, so the keyboard doesn't cover the row [y]. */
    fun setCover(height: Int, y: Int) {
        cover = height.toFloat()
        val margin = (viewHeight - cover) / 4
        val shown = top + y * scale
        if (cover > 0 && shown > viewHeight - cover - margin) {
            top -= shown - (viewHeight - cover - margin)
        }
        settle()
    }

    /** Moves the desktop as far as it goes and returns how much of the movement is left. */
    fun pan(dx: Float, dy: Float): Pair<Float, Float> {
        val oldLeft = left
        val oldTop = top
        left += dx
        top += dy
        settle()
        return Pair(dx - (left - oldLeft), dy - (top - oldTop))
    }

    /** Zooms with the point under ([x], [y]) staying where it is. */
    fun zoomBy(factor: Float, x: Float, y: Float) {
        val old = scale
        zoom = (zoom * factor).coerceIn(1f, MAX_ZOOM)
        val change = scale / old
        left = x - (x - left) * change
        top = y - (y - top) * change
        settle()
    }

    fun desktopX(x: Float) = ((x - left) / scale).toInt().coerceIn(0, maxOf(desktopWidth - 1, 0))
    fun desktopY(y: Float) = ((y - top) / scale).toInt().coerceIn(0, maxOf(desktopHeight - 1, 0))

    private fun settle() {
        left = settle(left, desktopWidth * scale, viewWidth)
        top = settle(top, desktopHeight * scale, viewHeight - cover)
    }

    /** Centres what fits, and leaves no gap beside what doesn't. */
    private fun settle(position: Float, size: Float, space: Float) =
        if (size <= space) (space - size) / 2 else position.coerceIn(space - size, 0f)

    private companion object {
        const val MAX_ZOOM = 5f
    }
}
