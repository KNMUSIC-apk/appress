package com.knmusic.appress.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameSignatureTest {
    @Test
    fun identicalFramesAreNotSignificant() {
        val a = IntArray(FrameSignature.GRID * FrameSignature.GRID) { 120 }
        assertFalse(FrameSignature.isSignificantChange(a, a.copyOf()))
    }

    @Test
    fun largeLumaShiftIsSignificant() {
        val a = IntArray(FrameSignature.GRID * FrameSignature.GRID) { 20 }
        val b = IntArray(a.size) { 200 }
        assertTrue(FrameSignature.isSignificantChange(a, b))
    }

    @Test
    fun firstFrameAlwaysCounts() {
        assertTrue(FrameSignature.isSignificantChange(null, IntArray(4)))
    }

    @Test
    fun meanDifferenceIsExact() {
        assertEquals(2.0, FrameSignature.meanAbsDifference(intArrayOf(0, 0, 0, 0), intArrayOf(2, 2, 2, 2)), 1e-9)
    }
}
