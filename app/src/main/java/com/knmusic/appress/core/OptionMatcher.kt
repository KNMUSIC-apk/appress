package com.knmusic.appress.core

/** Một dòng chữ OCR và khung bao của nó, toạ độ pixel trong ảnh đã cắt. */
data class OcrLine(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int)

/**
 * Ảnh đã cắt và cách đổi toạ độ của nó ra màn hình thật. [region] là tỷ lệ 0..1 của màn hình lúc chụp.
 * Giữ kích thước màn hình lúc chụp để phát hiện xoay màn hình trước khi chạm.
 */
data class CaptureFrame(
    val cropWidth: Int,
    val cropHeight: Int,
    val region: NormRect,
    val screenWidth: Int,
    val screenHeight: Int,
)

/** Điểm chạm trên màn hình thật. [score] là độ khớp chữ giữa dòng trên màn hình và lựa chọn đã nhận diện (0..1). */
data class TapTarget(val label: Char, val x: Float, val y: Float, val score: Double)

sealed interface MatchResult {
    data class Found(val target: TapTarget) : MatchResult
    data class Rejected(val reason: String) : MatchResult
}

/**
 * Đổi đáp án A–D thành điểm chạm. Chỉ trả về [MatchResult.Found] khi đúng một dòng OCR mang nhãn đó
 * và nội dung dòng khớp với lựa chọn đã nhận diện. Mọi trường hợp còn lại đều bị từ chối.
 */
object OptionMatcher {
    private val optionLine = Regex("^([A-Da-d])[.):]\\s+(.+)$")

    // shortcut: so khớp theo từ (Jaccard), không có khoảng cách ký tự; nâng cấp nếu OCR hay lệch dấu cách.
    private const val MIN_TEXT_SIMILARITY = 0.6

    fun match(answer: Answer, question: DetectedQuestion, lines: List<OcrLine>, frame: CaptureFrame): MatchResult {
        val label = answer.answer.singleOrNull()?.uppercaseChar()
            ?: return MatchResult.Rejected("Đáp án không phải một nhãn")
        val option = question.options.firstOrNull { it.label == label }
            ?: return MatchResult.Rejected("Câu hỏi không có lựa chọn $label")
        if (frame.cropWidth <= 0 || frame.cropHeight <= 0) return MatchResult.Rejected("Vùng chọn rỗng")

        val candidates = lines.mapNotNull { line ->
            val m = optionLine.find(TextNormalizer.normalize(line.text)) ?: return@mapNotNull null
            if (m.groupValues[1].uppercase() == label.toString()) line to m.groupValues[2] else null
        }
        if (candidates.isEmpty()) return MatchResult.Rejected("Không thấy dòng $label. trên màn hình")
        if (candidates.size > 1) return MatchResult.Rejected("Có ${candidates.size} dòng $label., không rõ dòng nào")

        val (line, body) = candidates.single()
        val similarity = similarity(body, option.text)
        if (similarity < MIN_TEXT_SIMILARITY) return MatchResult.Rejected("Chữ dòng $label không khớp lựa chọn đã đọc")

        val cx = (line.left + line.right) / 2f
        val cy = (line.top + line.bottom) / 2f
        val x = (frame.region.left + cx / frame.cropWidth * frame.region.width) * frame.screenWidth
        val y = (frame.region.top + cy / frame.cropHeight * frame.region.height) * frame.screenHeight
        if (x < 0f || y < 0f || x >= frame.screenWidth || y >= frame.screenHeight) {
            return MatchResult.Rejected("Điểm chạm nằm ngoài màn hình")
        }
        return MatchResult.Found(TapTarget(label, x, y, similarity))
    }

    /** Độ giống theo từ (Jaccard) sau khi bỏ dấu. Một bên rỗng thì bằng 0 để không chạm nhầm. */
    internal fun similarity(a: String, b: String): Double {
        val ta = words(a)
        val tb = words(b)
        if (ta.isEmpty() || tb.isEmpty()) return 0.0
        return ta.intersect(tb).size.toDouble() / ta.union(tb).size
    }

    private fun words(text: String): Set<String> =
        TextNormalizer.key(text).split(' ').filter { it.isNotEmpty() }.toSet()
}

/** Chế độ tự chọn đáp án. */
enum class SelectMode { CONFIRM, AUTO, MANUAL }

enum class PickAction { NONE, ASK, TAP }

object AutoSelectPolicy {
    /** Điểm tin cậy chung: độ tin cậy của AI nhân với độ khớp chữ trên màn hình. */
    fun score(answer: Answer, target: TapTarget): Double = answer.confidence * target.score

    /**
     * Chế độ Tự động chỉ tự chạm khi điểm đạt ngưỡng. Dưới ngưỡng thì hỏi lại, không tự chạm.
     * Chế độ Xác nhận luôn chờ người dùng. Chế độ Chỉ hiển thị không bao giờ chạm.
     */
    fun decide(mode: SelectMode, score: Double, threshold: Double): PickAction = when (mode) {
        SelectMode.MANUAL -> PickAction.NONE
        SelectMode.CONFIRM -> PickAction.ASK
        SelectMode.AUTO -> if (score >= threshold) PickAction.TAP else PickAction.ASK
    }
}
