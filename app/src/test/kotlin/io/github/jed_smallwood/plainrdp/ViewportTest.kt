package io.github.jed_smallwood.plainrdp

import org.junit.Assert.assertEquals
import org.junit.Test

class ViewportTest {
    private val viewport = Viewport().apply {
        setView(2000, 1200)
        setDesktop(1000, 500)
    }

    private fun assertAt(left: Float, top: Float) {
        assertEquals(left, viewport.left, 0.01f)
        assertEquals(top, viewport.top, 0.01f)
    }

    @Test fun centred() {
        assertAt(0f, 100f)
        assertEquals(2f, viewport.scale, 0f)
        assertEquals(500, viewport.desktopX(1000f))
        assertEquals(250, viewport.desktopY(600f))
    }

    @Test fun pointsStayOnTheDesktop() {
        assertEquals(0, viewport.desktopY(50f))
        assertEquals(499, viewport.desktopY(1199f))
        assertEquals(999, viewport.desktopX(2000f))
    }

    @Test fun zoomKeepsThePointInPlace() {
        viewport.zoomBy(2f, 1000f, 600f)
        assertEquals(500, viewport.desktopX(1000f))
        assertEquals(250, viewport.desktopY(600f))
        viewport.zoomBy(0.1f, 0f, 0f)
        assertEquals(1f, viewport.zoom, 0f)
        assertAt(0f, 100f)
    }

    @Test fun panStopsAtTheEdge() {
        assertEquals(Pair(10f, 20f), viewport.pan(10f, 20f))
        viewport.zoomBy(2f, 0f, 100f)
        assertAt(0f, 0f)
        assertEquals(Pair(0f, 0f), viewport.pan(-100f, -100f))
        assertEquals(Pair(50f, 0f), viewport.pan(150f, 50f))
    }

    @Test fun keyboardDoesNotCoverWhatWasTouched() {
        viewport.setDesktop(1000, 600)
        viewport.setCover(600, 550)
        assertAt(0f, -600f)
        viewport.setCover(0, 550)
        assertAt(0f, 0f)
        viewport.setCover(600, 10)
        assertAt(0f, 0f)
    }
}
