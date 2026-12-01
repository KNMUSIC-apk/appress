package com.knmusic.appress.core

/**
 * Chữ ký khung hình: lưới mẫu độ sáng nhỏ. So sánh hai chữ ký rẻ hơn nhiều so với OCR,
 * nên chỉ chạy OCR khi màn hình thực sự thay đổi.
 */
object FrameSignature {
    const val GRID = 24
    const val CHANGE_THRESHOLD = 6.0

    fun meanAbsDifference(previous: IntArray, current: IntArray): Double {
        require(previous.size == current.size) { "Chữ ký khác kích thước" }
        var total = 0L
        for (i in previous.indices) total += kotlin.math.abs(previous[i] - current[i])
        return total.toDouble() / previous.size
    }

    fun isSignificantChange(previous: IntArray?, current: IntArray): Boolean =
        previous == null || meanAbsDifference(previous, current) > CHANGE_THRESHOLD
}
