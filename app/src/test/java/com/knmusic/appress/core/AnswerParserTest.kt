package com.knmusic.appress.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerParserTest {
    private val abcd = setOf('A', 'B', 'C', 'D')

    private fun valid(result: ParseResult): Answer {
        assertTrue("Kết quả phải hợp lệ: $result", result is ParseResult.Valid)
        return (result as ParseResult.Valid).answer
    }

    @Test
    fun parsesStructuredJson() {
        val a = valid(AnswerParser.parse("""{"answer": "B", "explanation": "2+5x3=17", "confidence": 0.98}""", abcd))
        assertEquals("B", a.answer)
        assertEquals("2+5x3=17", a.explanation)
        assertEquals(0.98, a.confidence, 1e-9)
        assertFalse(a.lowConfidence)
    }

    @Test
    fun acceptsMarkdownFenceAndLowercaseLabel() {
        val raw = "```json\n{\"answer\": \"c.\", \"explanation\": null, \"confidence\": 0.9}\n```"
        val a = valid(AnswerParser.parse(raw, abcd))
        assertEquals("C", a.answer)
        assertNull(a.explanation)
    }

    @Test
    fun decodesEscapedExplanation() {
        val a = valid(AnswerParser.parse("""{"answer": "A", "explanation": "Dòng 1\nDòng \"2\"", "confidence": 1}""", abcd))
        assertEquals("Dòng 1\nDòng \"2\"", a.explanation)
    }

    @Test
    fun emptyAnswerIsMissingWithExplanationAsDetail() {
        val r = AnswerParser.parse("""{"answer": "", "explanation": "Thiếu hình vẽ", "confidence": 0}""", abcd)
        assertEquals("Thiếu hình vẽ", (r as ParseResult.Missing).detail)
    }

    @Test
    fun emptyAnswerWithoutExplanationGetsDefaultDetail() {
        val r = AnswerParser.parse("""{"answer": "", "explanation": "", "confidence": 0}""", abcd)
        assertTrue(r is ParseResult.Missing)
        assertTrue((r as ParseResult.Missing).detail.contains("không đủ thông tin"))
    }

    @Test
    fun rejectsLabelOutsideOptions() {
        val r = AnswerParser.parse("""{"answer": "E", "confidence": 0.99}""", abcd)
        assertTrue(r is ParseResult.Rejected)
    }

    @Test
    fun lowConfidenceAnswerIsKeptAndLabelled() {
        val a = valid(AnswerParser.parse("""{"answer": "A", "confidence": 0.2}""", abcd))
        assertEquals("A", a.answer)
        assertTrue(a.lowConfidence)
    }

    @Test
    fun rejectsMissingAnswerField() {
        val r = AnswerParser.parse("""{"explanation": "không có đáp án"}""", abcd)
        assertTrue(r is ParseResult.Rejected)
    }

    @Test
    fun openQuestionKeepsTextAnswer() {
        val a = valid(AnswerParser.parse("""{"answer": "x = 3", "confidence": 0.9}""", emptySet()))
        assertEquals("x = 3", a.answer)
    }
}
