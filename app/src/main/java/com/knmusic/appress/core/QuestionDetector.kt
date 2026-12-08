package com.knmusic.appress.core

data class Option(val label: Char, val text: String)

data class DetectedQuestion(val stem: String, val options: List<Option>) {
    val labels: Set<Char> = options.map { it.label }.toSet()

    /** Nhãn nằm giữa A và nhãn lớn nhất nhưng không có trong ảnh chụp, thường do chụp thiếu. */
    val missingLabels: List<Char> =
        if (options.isEmpty()) emptyList() else ('A'..options.maxOf { it.label }).filter { it !in labels }

    /** Khóa dùng cho cache và chống xử lý trùng. */
    val fingerprint: String = TextNormalizer.key(
        stem + " " + options.joinToString(" ") { "${it.label} ${it.text}" }
    )

    fun toPrompt(): String = buildString {
        appendLine(stem)
        options.forEach { appendLine("${it.label}. ${it.text}") }
    }.trim()
}

/**
 * Nhận diện câu hỏi (tiếng Việt và tiếng Anh) từ văn bản OCR của một khung hình.
 * Trả về null nếu không thấy câu hỏi rõ ràng, để không gọi AI cho nội dung không phải câu hỏi.
 */
class QuestionDetector {
    private val optionLine = Regex("^([A-Da-d])[.):]\\s+(.+)$")
    private val numberedMarker = Regex("(?i)^(câu|cau|question|problem|bài|bai)\\s*\\d+")
    private val enStart = Regex(
        "(?i)^(what|which|who|when|where|why|how|find|calculate|solve|choose|evaluate|determine|compute|simplify|identify|is|are|does|do)\\b"
    )
    private val viCue = Regex(
        "(?i)(bao nhiêu|là gì|là bao nhiêu|tại sao|vì sao|như thế nào|khi nào|ở đâu|đâu là|hãy|tính|giải|chọn|xác định|tìm|so sánh|cho biết|đúng hay sai)"
    )
    private val enCue = Regex("(?i)\\b(calculate|solve|determine|evaluate|choose)\\b")
    private val mathStatement = Regex("[=+*/^√∫∑]|\\d")
    private val hasDigit = Regex("\\d")

    fun detect(ocrText: String): DetectedQuestion? {
        val lines = ocrText.lines().map(TextNormalizer::normalize).filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null

        val optionCandidates = lines.mapNotNull { line ->
            optionLine.find(line)?.let { Option(it.groupValues[1][0].uppercaseChar(), it.groupValues[2]) }
        }
        // Chỉ coi là trắc nghiệm khi có ít nhất hai nhãn khác nhau.
        val hasOptions = optionCandidates.map { it.label }.distinct().size >= 2
        val options = if (hasOptions) optionCandidates.distinctBy { it.label } else emptyList()

        val stemLines = if (hasOptions) {
            lines.filterNot { optionLine.matches(it) }
        } else {
            lines
        }
        if (stemLines.isEmpty()) return null

        val questionIndex = stemLines.indexOfLast { isQuestionLine(it, hasOptions) }
        val index = when {
            questionIndex >= 0 -> questionIndex
            hasOptions -> stemLines.lastIndex
            else -> return null
        }

        val start = stemStart(stemLines, index)
        val stem = stemLines.subList(start, index + 1).joinToString(" ").take(MAX_STEM_CHARS)
        if (stem.length < MIN_STEM_CHARS) return null

        return DetectedQuestion(stem, options)
    }

    private fun isQuestionLine(line: String, hasOptions: Boolean): Boolean {
        if (line.contains('?')) return true
        if (numberedMarker.containsMatchIn(line)) return true
        if (enStart.containsMatchIn(line)) return true
        // Câu có từ khóa yêu cầu (tính, tìm, chọn...) chỉ tính khi có số hoặc có đáp án đi kèm,
        // để tránh bắt nhầm chữ trên giao diện như "Tìm kiếm" hay "Chọn ảnh".
        val cue = viCue.containsMatchIn(line) || enCue.containsMatchIn(line)
        return cue && (hasDigit.containsMatchIn(line) || hasOptions)
    }

    private fun stemStart(lines: List<String>, index: Int): Int {
        val marker = (maxOf(0, index - MARKER_LOOKBACK)..index).lastOrNull { numberedMarker.containsMatchIn(lines[it]) }
        if (marker != null) return marker
        if (index > 0 && mathStatement.containsMatchIn(lines[index - 1])) return index - 1
        return index
    }

    private companion object {
        const val MAX_STEM_CHARS = 1200
        const val MIN_STEM_CHARS = 6
        const val MARKER_LOOKBACK = 5
    }
}
