package com.knmusic.appress.core

import org.junit.Assert.assertEquals
import org.junit.Test

class CaptureCadenceTest {
    @Test
    fun idleUntilFirstChange() {
        assertEquals(500L, CaptureCadence().delayMs(0L))
    }

    @Test
    fun fastRightAfterChangeThenIdle() {
        val cadence = CaptureCadence()
        cadence.onChange(1_000L)
        assertEquals(250L, cadence.delayMs(1_500L))
        assertEquals(250L, cadence.delayMs(2_999L))
        assertEquals(500L, cadence.delayMs(3_000L))
    }

    @Test
    fun newChangeRestartsFastWindow() {
        val cadence = CaptureCadence()
        cadence.onChange(0L)
        cadence.onChange(10_000L)
        assertEquals(250L, cadence.delayMs(11_000L))
    }
}
