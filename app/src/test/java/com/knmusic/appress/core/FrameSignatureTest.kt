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
    fun smallTextChangeIsDetected() {
        // Khoảng 2% số ô đổi từ tối sang sáng: tương đương một đoạn chữ mới.
        val a = IntArray(FrameSignature.GRID * FrameSignature.GRID) { 0 }
        val b = a.copyOf().also { for (i in 0 until 20) it[i] = 255 }
        assertTrue(FrameSignature.isSignificantChange(a, b))
    }

    @Test
    fun faintNoiseIsIgnored() {
        val a = IntArray(FrameSignature.GRID * FrameSignature.GRID) { 100 }
        val b = IntArray(a.size) { if (it % 2 == 0) 101 else 100 }
        assertFalse(FrameSignature.isSignificantChange(a, b))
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
