package io.github.jed_smallwood.plainrdp

import androidx.compose.runtime.mutableStateMapOf
import kotlin.math.abs

enum class MouseButton(val ext: Boolean, val flag: Int) {
    Left(false, 0x1000),
    Right(false, 0x2000),
    Middle(false, 0x4000),
    Back(true, 0x0001),
    Forward(true, 0x0002),
}

/** The modifiers on the key bar. */
enum class ModifierKey(val evdev: Int) {
    Ctrl(Evdev.LEFT_CTRL),
    Shift(Evdev.LEFT_SHIFT),
    Alt(Evdev.LEFT_ALT),
    Win(Evdev.LEFT_META),
}

/** How long a modifier from the key bar stays down: for one key or click, or until released. */
enum class Hold { Once, Locked }

/**
 * Turns what the user does into RDP input. It keeps track of what's held
 * down, so nothing stays stuck in the session. Main thread only.
 */
class RemoteInput(private val sink: Sink) {
    interface Sink {
        fun key(down: Boolean, repeat: Boolean, evdev: Int)
        fun text(text: String)
        fun mouse(ext: Boolean, flags: Int, x: Int, y: Int)
        fun locks(flags: Int)
    }

    /** The key bar's modifiers that are down. */
    val modifiers = mutableStateMapOf<ModifierKey, Hold>()

    private val keys = linkedSetOf<Int>()
    private val buttons = linkedSetOf<MouseButton>()
    private var x = 0
    private var y = 0
    private var scrollX = 0f
    private var scrollY = 0f
    private var locks: Int? = null

    fun keyDown(evdev: Int, repeat: Boolean = false) {
        keys += evdev
        sink.key(true, repeat, evdev)
    }

    /** Does nothing for a key that went down before the session had the keyboard. */
    fun keyUp(evdev: Int) {
        if (!keys.remove(evdev)) return
        sink.key(false, false, evdev)
        if (evdev !in Evdev.MODIFIERS) releaseOnce()
    }

    fun press(evdev: Int) {
        keyDown(evdev)
        keyUp(evdev)
    }

    fun type(text: String) {
        val run = StringBuilder()
        fun flush() {
            if (run.isNotEmpty()) sink.text(run.toString())
            run.clear()
        }
        for (c in text) {
            val key = when (c) {
                '\n' -> Evdev.ENTER
                '\t' -> Evdev.TAB
                '\b' -> Evdev.BACKSPACE
                else -> null
            }
            if (key == null) {
                run.append(c)
            } else {
                flush()
                sink.key(true, false, key)
                sink.key(false, false, key)
            }
        }
        flush()
        if (text.isNotEmpty()) releaseOnce()
    }

    /** Presses a modifier until the next key or click, or releases it. */
    fun toggle(modifier: ModifierKey) {
        if (modifiers.remove(modifier) != null) {
            sink.key(false, false, modifier.evdev)
        } else {
            modifiers[modifier] = Hold.Once
            sink.key(true, false, modifier.evdev)
        }
    }

    /** Presses a modifier until it's toggled. */
    fun lock(modifier: ModifierKey) {
        if (modifiers.put(modifier, Hold.Locked) == null) sink.key(true, false, modifier.evdev)
    }

    fun move(x: Int, y: Int) {
        this.x = x
        this.y = y
        sink.mouse(false, MOVE, x, y)
    }

    fun button(button: MouseButton, down: Boolean) {
        if (down) {
            if (!buttons.add(button)) return
        } else if (!buttons.remove(button)) {
            return
        }
        sink.mouse(button.ext, if (down) button.flag or DOWN else button.flag, x, y)
        if (!down) releaseOnce()
    }

    fun click(button: MouseButton, x: Int, y: Int) {
        move(x, y)
        button(button, true)
        button(button, false)
    }

    /** In notches of a mouse wheel; right and up are positive. */
    fun scroll(dx: Float, dy: Float) {
        scrollX = wheel(scrollX + dx * NOTCH, HWHEEL)
        scrollY = wheel(scrollY + dy * NOTCH, WHEEL)
    }

    /** Sends the whole steps and returns what's left. */
    private fun wheel(amount: Float, axis: Int): Float {
        var left = amount
        while (abs(left) >= STEP) {
            val step = (abs(left) / STEP).toInt().coerceAtMost(NOTCH / STEP) * STEP
            // A negative amount is the low byte of its two's complement.
            val flags = if (left > 0) axis or step else axis or NEGATIVE or (0x100 - step)
            sink.mouse(false, flags, x, y)
            left -= if (left > 0) step else -step
        }
        return left
    }

    /** Which locks the keyboard shows as on. */
    fun setLocks(caps: Boolean, num: Boolean, scroll: Boolean) {
        val flags = (if (scroll) 1 else 0) or (if (num) 2 else 0) or (if (caps) 4 else 0)
        if (locks == flags) return
        locks = flags
        sink.locks(flags)
    }

    /** For when the session loses the keyboard and never hears of the releases. */
    fun releaseAll() {
        buttons.toList().forEach { button(it, false) }
        keys.toList().asReversed().forEach { sink.key(false, false, it) }
        keys.clear()
        modifiers.keys.toList().forEach(::toggle)
        scrollX = 0f
        scrollY = 0f
        locks = null
    }

    private fun releaseOnce() {
        modifiers.filterValues { it == Hold.Once }.keys.forEach(::toggle)
    }

    private companion object {
        const val MOVE = 0x0800
        const val DOWN = 0x8000
        const val WHEEL = 0x0200
        const val HWHEEL = 0x0400
        const val NEGATIVE = 0x0100

        /** RDP's units for a wheel notch, and the least worth sending. */
        const val NOTCH = 120
        const val STEP = 20
    }
}
