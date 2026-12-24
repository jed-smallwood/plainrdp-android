package io.github.jed_smallwood.plainrdp

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InputTest {
    private val sent = mutableListOf<String>()
    private val input = RemoteInput(object : RemoteInput.Sink {
        override fun key(down: Boolean, repeat: Boolean, evdev: Int) {
            sent += (if (down) "+" else "-") + evdev
        }

        override fun text(text: String) {
            sent += "'$text'"
        }

        override fun mouse(ext: Boolean, flags: Int, x: Int, y: Int) {
            sent += "%04x@%d,%d".format(flags, x, y)
        }

        override fun locks(flags: Int) {
            sent += "locks $flags"
        }
    })

    private fun check(vararg expected: String) {
        assertEquals(expected.toList(), sent)
        sent.clear()
    }

    @Test fun modifierHoldsForOneKey() {
        input.toggle(ModifierKey.Ctrl)
        input.type("c")
        input.type("c")
        check("+29", "'c'", "-29", "'c'")
    }

    @Test fun modifierHoldsForOneClick() {
        input.toggle(ModifierKey.Ctrl)
        input.click(MouseButton.Left, 5, 6)
        check("+29", "0800@5,6", "9000@5,6", "1000@5,6", "-29")
    }

    @Test fun lockedModifierStays() {
        input.lock(ModifierKey.Alt)
        input.press(Evdev.TAB)
        input.press(Evdev.TAB)
        input.toggle(ModifierKey.Alt)
        check("+56", "+15", "-15", "+15", "-15", "-56")
        assertTrue(input.modifiers.isEmpty())
    }

    @Test fun winAlone() {
        input.toggle(ModifierKey.Win)
        input.toggle(ModifierKey.Win)
        check("+125", "-125")
    }

    @Test fun nothingStaysDown() {
        input.keyDown(30)
        input.lock(ModifierKey.Shift)
        input.move(1, 2)
        input.button(MouseButton.Left, true)
        sent.clear()
        input.releaseAll()
        check("1000@1,2", "-30", "-42")
        input.keyUp(30)
        input.button(MouseButton.Left, false)
        check()
    }

    @Test fun newlinesAreKeys() {
        input.type("a\nb")
        check("'a'", "+28", "-28", "'b'")
    }

    @Test fun wheel() {
        input.scroll(0f, 1f)
        input.scroll(0f, -1f)
        check("0278@0,0", "0388@0,0")
        // Small movements add up.
        input.scroll(0.1f, 0f)
        check()
        input.scroll(0.1f, 0f)
        check("0414@0,0")
    }

    @Test fun locksAreSentWhenTheyChange() {
        input.setLocks(caps = true, num = false, scroll = false)
        input.setLocks(caps = true, num = false, scroll = false)
        input.setLocks(caps = false, num = true, scroll = false)
        check("locks 4", "locks 2")
    }

    @Test fun keyCodes() {
        // Where the key is comes first; its name is the fallback.
        assertEquals(16, evdevCode(16, KeyEvent.KEYCODE_A))
        assertEquals(30, evdevCode(0, KeyEvent.KEYCODE_A))
        assertEquals(58, evdevCode(0, KeyEvent.KEYCODE_CAPS_LOCK))
        assertEquals(88, evdevCode(0, KeyEvent.KEYCODE_F12))
        assertEquals(83, evdevCode(0, KeyEvent.KEYCODE_NUMPAD_DOT))
        assertEquals(100, evdevCode(0, KeyEvent.KEYCODE_ALT_RIGHT))
        assertEquals(111, evdevCode(0, KeyEvent.KEYCODE_FORWARD_DEL))
        assertEquals(127, evdevCode(0, KeyEvent.KEYCODE_MENU))
        assertNull(evdevCode(0, KeyEvent.KEYCODE_UNKNOWN))
    }

    @Test fun corrections() {
        assertEquals(Pair(0, "o"), correction("hell", "hello"))
        assertEquals(Pair(2, "e"), correction("tha", "te"))
        assertEquals(Pair(1, ""), correction("a😀", "a"))
    }
}
