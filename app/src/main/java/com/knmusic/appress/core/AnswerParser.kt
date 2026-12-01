package com.knmusic.appress.core

data class Answer(val answer: String, val explanation: String?, val confidence: Double)

sealed interface ParseResult {
    data class Valid(val answer: Answer) : ParseResult
    data class Rejected(val reason: String) : ParseResult
}

/** Đọc JSON mà AI trả về: {"answer": "B", "explanation": "...", "confidence": 0.98}. */
object AnswerParser {
    private val answerField = Regex("\"answer\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
    private val explanationField = Regex("\"explanation\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
    private val confidenceField = Regex("\"confidence\"\\s*:\\s*(\\d+(?:\\.\\d+)?)")
    private val leadingLabel = Regex("^([A-Da-d])(?![A-Za-z])")

    private const val MIN_CONFIDENCE = 0.5
    private const val MAX_OPEN_ANSWER_CHARS = 300
    private const val MAX_EXPLANATION_CHARS = 200

    /**
     * @param allowedLabels nhãn đáp án hợp lệ của câu trắc nghiệm; rỗng nghĩa là câu tự luận.
     */
    fun parse(raw: String, allowedLabels: Set<Char>): ParseResult {
        val answerRaw = answerField.find(raw)?.groupValues?.get(1)?.let(::unescape)?.trim()
            ?: return ParseResult.Rejected("Phản hồi AI thiếu trường answer")
        if (answerRaw.isEmpty()) return ParseResult.Rejected("AI không chắc chắn về câu hỏi này")

        val confidence = confidenceField.find(raw)?.groupValues?.get(1)?.toDoubleOrNull() ?: 1.0
        if (confidence < MIN_CONFIDENCE) return ParseResult.Rejected("Độ tin cậy thấp (${"%.2f".format(confidence)})")

        val answer = if (allowedLabels.isNotEmpty()) {
            val label = leadingLabel.find(answerRaw)?.groupValues?.get(1)?.uppercase()?.single()
                ?: return ParseResult.Rejected("Đáp án không phải nhãn A–D: $answerRaw")
            if (label !in allowedLabels) return ParseResult.Rejected("Đáp án $label không có trong lựa chọn")
            label.toString()
        } else {
            answerRaw.take(MAX_OPEN_ANSWER_CHARS)
        }

        val explanation = explanationField.find(raw)?.groupValues?.get(1)
            ?.let(::unescape)?.trim()?.take(MAX_EXPLANATION_CHARS)?.ifBlank { null }

        return ParseResult.Valid(Answer(answer, explanation, confidence))
    }

    private fun unescape(text: String): String =
        Regex("\\\\(.)").replace(text) { m ->
            when (val c = m.groupValues[1][0]) {
                'n' -> "\n"
                't' -> "\t"
                else -> c.toString()
            }
        }
}
