package io.github.jed_smallwood.plainrdp

import android.view.View
import android.view.inputmethod.BaseInputConnection

/**
 * The on-screen keyboard's way in. The session's text isn't known here, so
 * what the keyboard types or takes back is sent on as it happens.
 */
class TypingConnection(view: View, private val input: () -> RemoteInput?) :
    BaseInputConnection(view, false) {
    /** A word the keyboard may still change, as already typed into the session. */
    private var composing = ""

    override fun setComposingText(text: CharSequence, newCursorPosition: Int): Boolean {
        val (backspaces, typed) = correction(composing, text.toString())
        repeat(backspaces) { input()?.press(Evdev.BACKSPACE) }
        input()?.type(typed)
        composing = text.toString()
        return true
    }

    override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean {
        setComposingText(text, newCursorPosition)
        composing = ""
        return true
    }

    override fun finishComposingText(): Boolean {
        composing = ""
        return true
    }

    override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
        repeat(beforeLength) { input()?.press(Evdev.BACKSPACE) }
        repeat(afterLength) { input()?.press(Evdev.DELETE) }
        return true
    }

    override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int) =
        deleteSurroundingText(beforeLength, afterLength)

    override fun performEditorAction(actionCode: Int): Boolean {
        input()?.press(Evdev.ENTER)
        return true
    }
}

/** How to turn [old], just typed, into [new]: how many backspaces, then what to type. */
fun correction(old: String, new: String): Pair<Int, String> {
    val kept = old.commonPrefixWith(new)
    return Pair(old.codePointCount(kept.length, old.length), new.substring(kept.length))
}
