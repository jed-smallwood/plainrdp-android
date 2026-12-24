package io.github.jed_smallwood.plainrdp

import android.view.MotionEvent

/** A mouse or trackpad. */
class MouseInput(
    private val viewport: Viewport,
    private val touch: TouchInput,
    private val input: () -> RemoteInput?,
) {
    private var buttons = 0

    // A trackpad's two-finger swipe arrives as a drag without any button.
    private var swiping = false
    private var lastX = 0f
    private var lastY = 0f

    /** Takes touch, hover and other motion events alike. */
    fun onMotion(event: MotionEvent) {
        val input = input() ?: return
        when (event.actionMasked) {
            MotionEvent.ACTION_SCROLL -> {
                move(input, event)
                input.scroll(
                    event.getAxisValue(MotionEvent.AXIS_HSCROLL),
                    event.getAxisValue(MotionEvent.AXIS_VSCROLL),
                )
                return
            }
            MotionEvent.ACTION_DOWN -> {
                swiping = event.buttonState == 0
                lastX = event.x
                lastY = event.y
            }
            MotionEvent.ACTION_MOVE -> if (swiping) {
                touch.scroll(event.x - lastX, event.y - lastY)
                lastX = event.x
                lastY = event.y
            }
        }
        if (!swiping) {
            move(input, event)
            for ((bit, button) in BUTTONS) {
                if ((event.buttonState xor buttons) and bit != 0) {
                    input.button(button, event.buttonState and bit != 0)
                }
            }
            buttons = event.buttonState
        }
        if (event.actionMasked == MotionEvent.ACTION_UP ||
            event.actionMasked == MotionEvent.ACTION_CANCEL
        ) swiping = false
    }

    private fun move(input: RemoteInput, event: MotionEvent) =
        input.move(viewport.desktopX(event.x), viewport.desktopY(event.y))

    private companion object {
        val BUTTONS = listOf(
            MotionEvent.BUTTON_PRIMARY to MouseButton.Left,
            MotionEvent.BUTTON_SECONDARY to MouseButton.Right,
            MotionEvent.BUTTON_TERTIARY to MouseButton.Middle,
            MotionEvent.BUTTON_BACK to MouseButton.Back,
            MotionEvent.BUTTON_FORWARD to MouseButton.Forward,
        )
    }
}
