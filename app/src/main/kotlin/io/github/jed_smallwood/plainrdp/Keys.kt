package io.github.jed_smallwood.plainrdp

import android.view.KeyEvent

/** Linux key codes, from linux/input-event-codes.h. */
object Evdev {
    const val ESC = 1
    const val BACKSPACE = 14
    const val TAB = 15
    const val ENTER = 28
    const val LEFT_CTRL = 29
    const val LEFT_SHIFT = 42
    const val RIGHT_SHIFT = 54
    const val LEFT_ALT = 56
    const val F1 = 59
    const val F11 = 87
    const val F12 = 88
    const val RIGHT_CTRL = 97
    const val RIGHT_ALT = 100
    const val HOME = 102
    const val UP = 103
    const val PAGE_UP = 104
    const val LEFT = 105
    const val RIGHT = 106
    const val END = 107
    const val DOWN = 108
    const val PAGE_DOWN = 109
    const val INSERT = 110
    const val DELETE = 111
    const val LEFT_META = 125
    const val RIGHT_META = 126

    val MODIFIERS = setOf(
        LEFT_CTRL, RIGHT_CTRL, LEFT_SHIFT, RIGHT_SHIFT, LEFT_ALT, RIGHT_ALT, LEFT_META, RIGHT_META,
    )

    /** F1 to F12. */
    fun function(n: Int): Int = if (n <= 10) F1 + n - 1 else F11 + n - 11
}

/**
 * The Linux key code of a key event: where the key is, whatever the layout.
 * Events that don't come from a real keyboard have none, so go by the key's
 * name there. Null if the key isn't known.
 */
fun evdevCode(scanCode: Int, keyCode: Int): Int? = if (scanCode != 0) scanCode else NAMED[keyCode]

private val NAMED: Map<Int, Int> = buildMap {
    // Runs of keys next to each other, in the order of their Linux codes.
    fun row(first: Int, vararg keys: Int) = keys.forEachIndexed { i, key -> put(key, first + i) }
    row(
        1, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_3,
        KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_7,
        KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_MINUS,
        KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_Q,
        KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_E, KeyEvent.KEYCODE_R, KeyEvent.KEYCODE_T,
        KeyEvent.KEYCODE_Y, KeyEvent.KEYCODE_U, KeyEvent.KEYCODE_I, KeyEvent.KEYCODE_O,
        KeyEvent.KEYCODE_P, KeyEvent.KEYCODE_LEFT_BRACKET, KeyEvent.KEYCODE_RIGHT_BRACKET,
        KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_A,
        KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_F, KeyEvent.KEYCODE_G,
        KeyEvent.KEYCODE_H, KeyEvent.KEYCODE_J, KeyEvent.KEYCODE_K, KeyEvent.KEYCODE_L,
        KeyEvent.KEYCODE_SEMICOLON, KeyEvent.KEYCODE_APOSTROPHE, KeyEvent.KEYCODE_GRAVE,
        KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_BACKSLASH, KeyEvent.KEYCODE_Z,
        KeyEvent.KEYCODE_X, KeyEvent.KEYCODE_C, KeyEvent.KEYCODE_V, KeyEvent.KEYCODE_B,
        KeyEvent.KEYCODE_N, KeyEvent.KEYCODE_M, KeyEvent.KEYCODE_COMMA, KeyEvent.KEYCODE_PERIOD,
        KeyEvent.KEYCODE_SLASH, KeyEvent.KEYCODE_SHIFT_RIGHT, KeyEvent.KEYCODE_NUMPAD_MULTIPLY,
        KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_CAPS_LOCK,
    )
    for (n in 1..12) put(KeyEvent.KEYCODE_F1 + n - 1, Evdev.function(n))
    row(
        69, KeyEvent.KEYCODE_NUM_LOCK, KeyEvent.KEYCODE_SCROLL_LOCK, KeyEvent.KEYCODE_NUMPAD_7,
        KeyEvent.KEYCODE_NUMPAD_8, KeyEvent.KEYCODE_NUMPAD_9, KeyEvent.KEYCODE_NUMPAD_SUBTRACT,
        KeyEvent.KEYCODE_NUMPAD_4, KeyEvent.KEYCODE_NUMPAD_5, KeyEvent.KEYCODE_NUMPAD_6,
        KeyEvent.KEYCODE_NUMPAD_ADD, KeyEvent.KEYCODE_NUMPAD_1, KeyEvent.KEYCODE_NUMPAD_2,
        KeyEvent.KEYCODE_NUMPAD_3, KeyEvent.KEYCODE_NUMPAD_0, KeyEvent.KEYCODE_NUMPAD_DOT,
    )
    row(
        96, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_CTRL_RIGHT,
        KeyEvent.KEYCODE_NUMPAD_DIVIDE, KeyEvent.KEYCODE_SYSRQ, KeyEvent.KEYCODE_ALT_RIGHT,
    )
    row(
        102, KeyEvent.KEYCODE_MOVE_HOME, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_PAGE_UP,
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MOVE_END,
        KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_INSERT,
        KeyEvent.KEYCODE_FORWARD_DEL,
    )
    put(KeyEvent.KEYCODE_BREAK, 119)
    row(125, KeyEvent.KEYCODE_META_LEFT, KeyEvent.KEYCODE_META_RIGHT, KeyEvent.KEYCODE_MENU)
}
