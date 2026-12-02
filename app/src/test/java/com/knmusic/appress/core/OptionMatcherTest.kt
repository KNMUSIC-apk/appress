package com.knmusic.appress.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OptionMatcherTest {
    private val question = DetectedQuestion(
        stem = "Câu 1: Tính 2 + 2 bằng bao nhiêu?",
        options = listOf(Option('A', "3"), Option('B', "4"), Option('C', "5"), Option('D', "6")),
    )

    // Ảnh cắt 200×400, vùng chọn chiếm 10–90% chiều ngang và 20–80% chiều dọc của màn hình 1080×2400.
    private val frame = CaptureFrame(
        cropWidth = 200,
        cropHeight = 400,
        region = NormRect(0.1f, 0.2f, 0.9f, 0.8f),
        screenWidth = 1080,
        screenHeight = 2400,
    )

    private fun line(text: String, top: Int) = OcrLine(text, left = 20, top = top, right = 80, bottom = top + 20)

    private val lines = listOf(
        line("Câu 1: Tính 2 + 2 bằng bao nhiêu?", top = 10),
        line("A. 3", top = 60),
        line("B. 4", top = 100),
        line("C. 5", top = 140),
        line("D. 6", top = 180),
    )

    @Test
    fun mapsOptionCenterToScreenCoordinates() {
        val result = OptionMatcher.match(Answer("B", null, 0.95), question, lines, frame)
        val target = (result as MatchResult.Found).target
        // Tâm dòng B: (50, 110) trong ảnh cắt → x = (0.1 + 50/200·0.8)·1080, y = (0.2 + 110/400·0.6)·2400
        assertEquals('B', target.label)
        assertEquals(324f, target.x, 0.5f)
        assertEquals(876f, target.y, 0.5f)
        assertEquals(1.0, target.score, 1e-9)
    }

    @Test
    fun rejectsWhenTwoLinesCarryTheSameLabel() {
        val dup = lines + line("B. 4", top = 300)
        val result = OptionMatcher.match(Answer("B", null, 0.95), question, dup, frame)
        assertTrue(result is MatchResult.Rejected)
    }

    @Test
    fun rejectsWhenOcrTextDoesNotMatchDetectedOption() {
        val wrong = lines.map { if (it.text == "B. 4") it.copy(text = "B. 99") else it }
        val result = OptionMatcher.match(Answer("B", null, 0.95), question, wrong, frame)
        assertTrue(result is MatchResult.Rejected)
    }

    @Test
    fun rejectsWhenLabelIsNotOnScreen() {
        val noC = lines.filterNot { it.text.startsWith("C.") }
        val result = OptionMatcher.match(Answer("C", null, 0.95), question, noC, frame)
        assertTrue(result is MatchResult.Rejected)
    }

    @Test
    fun rejectsAnswerOutsideOptions() {
        val result = OptionMatcher.match(Answer("E", null, 0.95), question, lines, frame)
        assertTrue(result is MatchResult.Rejected)
    }

    @Test
    fun similarityIgnoresDiacriticsAndCase() {
        assertEquals(1.0, OptionMatcher.similarity("Hà Nội", "ha noi"), 1e-9)
        assertEquals(0.0, OptionMatcher.similarity("", "4"), 1e-9)
    }
}
