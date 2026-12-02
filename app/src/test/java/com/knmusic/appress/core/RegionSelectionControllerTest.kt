package com.knmusic.appress.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RegionSelectionControllerTest {
    private val w = 1000f
    private val h = 1000f

    private fun drawn(c: RegionSelectionController, x1: Float, y1: Float, x2: Float, y2: Float) {
        c.begin(x1, y1, w, h)
        c.drag(x2, y2, w, h)
        c.end()
    }

    @Test
    fun dragDrawsNormalizedRect() {
        val c = RegionSelectionController()
        drawn(c, 100f, 200f, 500f, 600f)
        val r = c.rect!!
        assertEquals(0.1f, r.left, 1e-4f)
        assertEquals(0.2f, r.top, 1e-4f)
        assertEquals(0.5f, r.right, 1e-4f)
        assertEquals(0.6f, r.bottom, 1e-4f)
    }

    @Test
    fun reverseDragStillGivesOrderedRect() {
        val c = RegionSelectionController()
        drawn(c, 500f, 600f, 100f, 200f)
        assertEquals(0.1f, c.rect!!.left, 1e-4f)
        assertEquals(0.6f, c.rect!!.bottom, 1e-4f)
    }

    @Test
    fun singleTapIsNotConfirmable() {
        val c = RegionSelectionController()
        drawn(c, 300f, 300f, 302f, 301f)
        assertNull(c.confirmable())
    }

    @Test
    fun moveIsClampedInsideScreen() {
        val c = RegionSelectionController()
        drawn(c, 200f, 200f, 400f, 400f)
        c.begin(300f, 300f, w, h)
        c.drag(-500f, -500f, w, h)
        c.end()
        val r = c.rect!!
        assertEquals(0f, r.left, 1e-4f)
        assertEquals(0f, r.top, 1e-4f)
        assertEquals(0.2f, r.width, 1e-4f)
    }

    @Test
    fun dragCornerResizesRect() {
        val c = RegionSelectionController()
        drawn(c, 200f, 200f, 400f, 400f)
        c.begin(200f, 200f, w, h)
        c.drag(100f, 100f, w, h)
        c.end()
        assertEquals(0.1f, c.rect!!.left, 1e-4f)
        assertEquals(0.1f, c.rect!!.top, 1e-4f)
        assertEquals(0.4f, c.rect!!.right, 1e-4f)
    }

    @Test
    fun resetClearsSelection() {
        val c = RegionSelectionController()
        drawn(c, 100f, 100f, 500f, 500f)
        c.reset()
        assertNull(c.rect)
        assertNull(c.confirmable())
    }
}
