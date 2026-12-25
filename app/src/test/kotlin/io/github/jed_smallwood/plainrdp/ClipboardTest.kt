package io.github.jed_smallwood.plainrdp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ClipboardTest {
    @Test fun lineEndings() {
        assertEquals("a\r\nb\r\n\r\nc", toWindowsLines("a\nb\n\nc"))
        assertEquals("a\r\nb", toWindowsLines("a\r\nb"))
        assertEquals("a\nb\n", toAndroidLines("a\r\nb\r\n"))
        assertEquals("50%\r100%", toAndroidLines("50%\r100%"))
    }

    private fun header(width: Int, height: Int, bits: Int, compression: Int = 0, size: Int = 40) =
        ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(size).putInt(width).putInt(height)
            .putShort(1).putShort(bits.toShort()).putInt(compression).array()

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private fun Dib.pixels() = List(height) { y -> IntArray(width).also { readRow(y, it) }.toList() }

    private val red = 0xFFFF0000.toInt()
    private val green = 0xFF00FF00.toInt()
    private val blue = 0xFF0000FF.toInt()
    private val white = 0xFFFFFFFF.toInt()

    @Test fun readsWindowsBitmaps() {
        val expected = listOf(listOf(red, green), listOf(blue, white))
        // Bottom row first, and a fourth byte of zero.
        val pixels = bytes(255, 0, 0, 0, 255, 255, 255, 0, 0, 0, 255, 0, 0, 255, 0, 0)
        assertEquals(expected, Dib.parse(header(2, 2, 32) + pixels)!!.pixels())
        // Masks after a short header, or inside a long one.
        assertEquals(expected, Dib.parse(header(2, 2, 32, 3) + ByteArray(12) + pixels)!!.pixels())
        assertEquals(expected, Dib.parse(header(2, 2, 32, 3, 124) + pixels)!!.pixels())
        // Top row first, with rows padded to eight bytes.
        val padded = bytes(0, 0, 255, 0, 255, 0, 0, 0, 255, 0, 0, 255, 255, 255, 0, 0)
        assertEquals(expected, Dib.parse(header(2, -2, 24) + padded)!!.pixels())
    }

    @Test fun readsTransparency() {
        val dib = Dib.parse(header(2, 1, 32) + bytes(0, 0, 255, 128, 0, 0, 0, 0))!!
        assertEquals(listOf(listOf(0x80FF0000.toInt(), 0)), dib.pixels())
    }

    @Test fun writesWindowsBitmaps() {
        val picture = listOf(listOf(red, green, blue), listOf(white, 0, 0x80000000.toInt()))
        val dib = Dib.parse(Dib.write(3, 2) { y, row -> picture[y].forEachIndexed(row::set) })!!
        // What's transparent goes on white.
        val gray = 0xFF7F7F7F.toInt()
        assertEquals(listOf(listOf(red, green, blue), listOf(white, white, gray)), dib.pixels())
    }

    @Test fun refusesBrokenBitmaps() {
        assertNull(Dib.parse(bytes(1, 2, 3)))
        assertNull(Dib.parse(header(100, 100, 32)))
        assertNull(Dib.parse(header(70000, 1, 32) + ByteArray(280000)))
        assertNull(Dib.parse(header(16384, Int.MIN_VALUE, 32) + ByteArray(100)))
        assertNull(Dib.parse(header(2, 2, 8) + ByteArray(100)))
        assertNull(Dib.parse(header(2, 2, 32).also { it[0] = -1; it[3] = 127 } + ByteArray(100)))
        assertNull(Dib.parse(header(2, 2, 32).also { it[35] = 127 } + ByteArray(100)))
    }
}
