package com.knmusic.appress.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionDetectorTest {
    private val detector = QuestionDetector()

    @Test
    fun vietnameseMultipleChoiceWithMarker() {
        val q = detector.detect(
            """
            Câu 3: Hãy tính 2 + 5 x 3
            A. 17
            B. 21
            C. 25
            D. 30
            """.trimIndent()
        )
        requireNotNull(q)
        assertEquals("Câu 3: Hãy tính 2 + 5 x 3", q.stem)
        assertEquals(listOf('A', 'B', 'C', 'D'), q.options.map { it.label })
        assertEquals("21", q.options[1].text)
    }

    @Test
    fun englishQuestionWithQuestionMark() {
        val q = detector.detect("What is the capital of France?\nA) Berlin\nB) Paris")
        requireNotNull(q)
        assertEquals("What is the capital of France?", q.stem)
        assertEquals(setOf('A', 'B'), q.labels)
    }

    @Test
    fun englishCalculateWithoutQuestionMarkNeedsNumber() {
        val q = detector.detect("Calculate the derivative of y = x^2")
        assertTrue(q != null)
    }

    @Test
    fun vietnameseMathStatementWithoutQuestionMark() {
        val q = detector.detect("Tính đạo hàm của y = x^2")
        assertTrue(q != null)
    }

    @Test
    fun uiLabelsAreNotQuestions() {
        assertNull(detector.detect("Trang chủ\nCài đặt\nLịch sử"))
        assertNull(detector.detect("Tìm kiếm"))
        assertNull(detector.detect("Chọn ảnh"))
    }

    @Test
    fun emptyOrNoiseIsNull() {
        assertNull(detector.detect(""))
        assertNull(detector.detect("? ?"))
    }

    @Test
    fun optionLabelsAloneWithOneLetterAreNotMultipleChoice() {
        // Chỉ một nhãn không đủ để là trắc nghiệm; dòng "A. ..." được giữ lại như nội dung đề.
        val q = detector.detect("A. Cho tam giác đều cạnh 4 cm\nHãy tính diện tích?")
        requireNotNull(q)
        assertTrue(q.options.isEmpty())
    }

    @Test
    fun ocrVariantsShareFingerprint() {
        val a = detector.detect("Câu 3: Hãy tính 2 + 5 x 3\nA. 17\nB. 21")
        val b = detector.detect("Cau 3: Hay tinh 2 + 5 x 3\nA. 17\nB. 21")
        requireNotNull(a)
        requireNotNull(b)
        assertEquals(a.fingerprint, b.fingerprint)
    }
}
