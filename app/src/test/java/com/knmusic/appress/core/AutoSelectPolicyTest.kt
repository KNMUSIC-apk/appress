package com.knmusic.appress.core

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoSelectPolicyTest {
    @Test
    fun scoreMultipliesAiConfidenceByOcrMatch() {
        val target = TapTarget('B', 0f, 0f, score = 0.5)
        assertEquals(0.45, AutoSelectPolicy.score(Answer("B", null, 0.9), target), 1e-9)
    }

    @Test
    fun manualModeNeverTaps() {
        assertEquals(PickAction.NONE, AutoSelectPolicy.decide(SelectMode.MANUAL, 1.0, 0.5))
    }

    @Test
    fun confirmModeAlwaysAsks() {
        assertEquals(PickAction.ASK, AutoSelectPolicy.decide(SelectMode.CONFIRM, 1.0, 0.5))
    }

    @Test
    fun autoModeTapsOnlyAtOrAboveThreshold() {
        assertEquals(PickAction.TAP, AutoSelectPolicy.decide(SelectMode.AUTO, 0.75, 0.75))
        assertEquals(PickAction.TAP, AutoSelectPolicy.decide(SelectMode.AUTO, 0.9, 0.75))
        assertEquals(PickAction.ASK, AutoSelectPolicy.decide(SelectMode.AUTO, 0.74, 0.75))
    }
}
