package com.knmusic.appress.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuestionHistoryTest {
    private fun q(stem: String) = DetectedQuestion(stem, listOf(Option('A', "1"), Option('B', "2")))
    private val answerA = Answer("A", null, 0.9)

    @Test
    fun rememberedQuestionIsFoundByFingerprint() {
        val h = QuestionHistory()
        h.remember(q("Câu 1: Tính 1 + 1?"), answerA)
        assertEquals(answerA, h.find(q("CAU 1: TINH 1 + 1?").fingerprint))
    }

    @Test
    fun unknownQuestionIsNotFound() {
        val h = QuestionHistory()
        assertNull(h.find(q("Câu 9: khác?").fingerprint))
    }

    @Test
    fun historyIsNewestFirstAndDeduplicated() {
        val h = QuestionHistory()
        h.remember(q("Câu 1: một?"), answerA, 1)
        h.remember(q("Câu 2: hai?"), answerA, 2)
        h.remember(q("Câu 1: một?"), Answer("B", null, 0.8), 3)
        val entries = h.entries.value
        assertEquals(2, entries.size)
        assertEquals(3L, entries[0].solvedAtMillis)
        assertEquals("B", entries[0].answer.answer)
    }

    @Test
    fun capacityEvictsOldest() {
        val h = QuestionHistory(capacity = 2)
        h.remember(q("Câu 1: một?"), answerA, 1)
        h.remember(q("Câu 2: hai?"), answerA, 2)
        h.remember(q("Câu 3: ba?"), answerA, 3)
        assertNull(h.find(q("Câu 1: một?").fingerprint))
        assertEquals(2, h.entries.value.size)
    }
}
