package com.knmusic.appress.core

data class Answer(val answer: String, val explanation: String?, val confidence: Double) {
    /** Đáp án vẫn được hiện, nhưng phải ghi rõ độ tin cậy thấp. */
    val lowConfidence: Boolean get() = confidence < AnswerParser.LOW_CONFIDENCE
}

sealed interface ParseResult {
    data class Valid(val answer: Answer) : ParseResult

    /** AI không chọn được đáp án vì thiếu thông tin. [detail] nói rõ thiếu gì (lấy từ explanation). */
    data class Missing(val detail: String) : ParseResult

    /** Phản hồi sai định dạng hoặc nhãn không có trong lựa chọn. */
    data class Rejected(val reason: String) : ParseResult
}

/** Đọc JSON mà AI trả về: {"answer": "B", "explanation": "...", "confidence": 0.98}. */
object AnswerParser {
    private val answerField = Regex("\"answer\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
    private val explanationField = Regex("\"explanation\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
    private val confidenceField = Regex("\"confidence\"\\s*:\\s*(\\d+(?:\\.\\d+)?)")
    private val leadingLabel = Regex("^([A-Da-d])(?![A-Za-z])")

    const val LOW_CONFIDENCE = 0.5
    private const val MAX_OPEN_ANSWER_CHARS = 300
    private const val MAX_EXPLANATION_CHARS = 200

    /**
     * @param allowedLabels nhãn đáp án hợp lệ của câu trắc nghiệm; rỗng nghĩa là câu tự luận.
     * Độ tin cậy thấp không bị loại: đáp án vẫn trả về kèm [Answer.lowConfidence].
     */
    fun parse(raw: String, allowedLabels: Set<Char>): ParseResult {
        val explanation = explanationField.find(raw)?.groupValues?.get(1)
            ?.let(::unescape)?.trim()?.take(MAX_EXPLANATION_CHARS)?.ifBlank { null }
        val answerRaw = answerField.find(raw)?.groupValues?.get(1)?.let(::unescape)?.trim()
            ?: return ParseResult.Rejected("Phản hồi AI thiếu trường answer")
        if (answerRaw.isEmpty()) {
            return ParseResult.Missing(explanation ?: "AI không đủ thông tin để chọn đáp án")
        }

        val confidence = confidenceField.find(raw)?.groupValues?.get(1)?.toDoubleOrNull() ?: 1.0
        val answer = if (allowedLabels.isNotEmpty()) {
            val label = leadingLabel.find(answerRaw)?.groupValues?.get(1)?.uppercase()?.single()
                ?: return ParseResult.Rejected("Đáp án không phải nhãn A–D: $answerRaw")
            if (label !in allowedLabels) return ParseResult.Rejected("Đáp án $label không có trong lựa chọn")
            label.toString()
        } else {
            answerRaw.take(MAX_OPEN_ANSWER_CHARS)
        }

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
