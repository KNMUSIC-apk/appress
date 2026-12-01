package com.knmusic.appress.core

import org.junit.Assert.assertEquals
import org.junit.Test

class TextNormalizerTest {
    @Test
    fun normalizeCollapsesWhitespaceAndTrims() {
        assertEquals("Câu 1: Tính 2 + 3", TextNormalizer.normalize("  Câu 1:\t Tính   2 + 3  "))
    }

    @Test
    fun keyIgnoresVietnameseDiacriticsAndCase() {
        assertEquals(TextNormalizer.key("Câu 3: Hãy tính"), TextNormalizer.key("CAU 3: HAY TINH"))
        assertEquals("duong kinh", TextNormalizer.key("Đường kính"))
    }

    @Test
    fun keyRemovesOcrNoiseButKeepsMathSymbols() {
        assertEquals("what is 2+2 ?", TextNormalizer.key("What   is 2+2 ?!"))
    }

    @Test
    fun emptyInputGivesEmptyKey() {
        assertEquals("", TextNormalizer.key("   \n  "))
    }
}
