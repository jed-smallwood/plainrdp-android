package io.github.jed_smallwood.plainrdp

import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Fingers on the desktop:
 * - tap clicks, and one or two fingers scroll;
 * - touch and hold, then drag, drags;
 * - touch and hold, then let go, right-clicks, and so does a tap with two
 *   fingers;
 * - pinching zooms. When zoomed in, scrolling moves the picture first, and
 *   what's in it once the picture's edge is reached.
 */
class TouchInput(
    private val view: View,
    private val viewport: Viewport,
    private val input: () -> RemoteInput?,
) {
    private enum class State { Idle, OneDown, Held, Dragging, TwoDown, Scrolling, Pinching, Finished }

    private var state = State.Idle
    private var startX = 0f
    private var startY = 0f
    private var startTime = 0L
    private var lastX = 0f
    private var lastY = 0f
    private var startSpan = 0f
    private var lastSpan = 0f

    // The last tap, so a second one nearby makes a double click.
    private var tapX = 0f
    private var tapY = 0f
    private var tapTime = Long.MIN_VALUE / 2

    private val config = ViewConfiguration.get(view.context)
    private val slop = config.scaledTouchSlop.toFloat()
    private val doubleTapSlop = config.scaledDoubleTapSlop.toFloat()
    private val notch = NOTCH_DP * view.resources.displayMetrics.density

    private val longPress = Runnable {
        state = State.Held
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    fun onTouch(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                state = State.OneDown
                startTime = event.eventTime
                startX = event.x
                startY = event.y
                if (event.eventTime - tapTime < ViewConfiguration.getDoubleTapTimeout() &&
                    hypot(startX - tapX, startY - tapY) < doubleTapSlop
                ) {
                    // Servers want both clicks of a double click in the same place.
                    startX = tapX
                    startY = tapY
                }
                lastX = event.x
                lastY = event.y
                view.postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                view.removeCallbacks(longPress)
                // The first finger may have moved a little before the second landed.
                if ((state == State.OneDown || state == State.Scrolling) && event.pointerCount == 2) {
                    state = State.TwoDown
                    startX = centreX(event)
                    startY = centreY(event)
                    startSpan = span(event)
                } else {
                    finish()
                }
            }

            MotionEvent.ACTION_MOVE -> onMove(event)

            MotionEvent.ACTION_POINTER_UP -> {
                if (state == State.TwoDown && event.eventTime - startTime < TWO_FINGER_TAP_MS) {
                    click(MouseButton.Right, startX, startY)
                }
                finish()
            }

            MotionEvent.ACTION_UP -> {
                if (state == State.OneDown) {
                    click(MouseButton.Left, startX, startY)
                    tapX = startX
                    tapY = startY
                    tapTime = event.eventTime
                } else if (state == State.Held) {
                    click(MouseButton.Right, startX, startY)
                }
                finish()
                state = State.Idle
            }

            MotionEvent.ACTION_CANCEL -> {
                finish()
                state = State.Idle
            }
        }
    }

    private fun onMove(event: MotionEvent) {
        if (event.pointerCount < 2) {
            onMoveOne(event)
            return
        }

        val x = centreX(event)
        val y = centreY(event)
        val span = span(event)
        if (state == State.TwoDown) {
            val moved = hypot(x - startX, y - startY)
            val stretched = abs(span - startSpan)
            if (moved <= slop && stretched <= slop) return
            if (stretched > moved) {
                state = State.Pinching
            } else {
                state = State.Scrolling
                // The wheel goes to what's under the pointer.
                move(startX, startY)
            }
            lastX = startX
            lastY = startY
            lastSpan = startSpan
        }
        if (state == State.Pinching) {
            viewport.pan(x - lastX, y - lastY)
            if (span > 0 && lastSpan > 0) viewport.zoomBy(span / lastSpan, x, y)
            view.invalidate()
        } else if (state == State.Scrolling) {
            scroll(x - lastX, y - lastY)
        }
        lastX = x
        lastY = y
        lastSpan = span
    }

    private fun onMoveOne(event: MotionEvent) {
        val moved = hypot(event.x - lastX, event.y - lastY) > slop
        if (state == State.OneDown && moved) {
            view.removeCallbacks(longPress)
            state = State.Scrolling
            // The wheel goes to what's under the pointer.
            move(startX, startY)
        } else if (state == State.Held && moved) {
            state = State.Dragging
            move(startX, startY)
            input()?.button(MouseButton.Left, true)
        }
        if (state == State.Dragging) {
            move(event.x, event.y)
        } else if (state == State.Scrolling) {
            scroll(event.x - lastX, event.y - lastY)
            lastX = event.x
            lastY = event.y
        }
    }

    /** Moves what's on the screen with the fingers: the picture first, then what's in it. */
    fun scroll(dx: Float, dy: Float) {
        val (restX, restY) = viewport.pan(dx, dy)
        view.invalidate()
        input()?.scroll(-restX / notch, restY / notch)
    }

    private fun finish() {
        view.removeCallbacks(longPress)
        if (state == State.Dragging) input()?.button(MouseButton.Left, false)
        state = State.Finished
    }

    private fun move(x: Float, y: Float) {
        input()?.move(viewport.desktopX(x), viewport.desktopY(y))
    }

    private fun click(button: MouseButton, x: Float, y: Float) {
        input()?.click(button, viewport.desktopX(x), viewport.desktopY(y))
    }

    private fun centreX(event: MotionEvent) = (event.getX(0) + event.getX(1)) / 2
    private fun centreY(event: MotionEvent) = (event.getY(0) + event.getY(1)) / 2
    private fun span(event: MotionEvent) =
        hypot(event.getX(0) - event.getX(1), event.getY(0) - event.getY(1))

    private companion object {
        /** How far fingers move for one notch of the wheel. */
        const val NOTCH_DP = 48
        const val TWO_FINGER_TAP_MS = 300
    }
}
