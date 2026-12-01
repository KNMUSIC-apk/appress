package com.knmusic.appress.core

import java.text.Normalizer

object TextNormalizer {
    private val whitespace = Regex("\\s+")
    private val diacritics = Regex("\\p{M}+")
    private val nonKeyChars = Regex("[^a-z0-9+\\-*/=^().,?\\s]")

    /** Làm gọn văn bản OCR để hiển thị: đồng nhất khoảng trắng, cắt đầu cuối. */
    fun normalize(raw: String): String =
        raw.replace(' ', ' ').replace(whitespace, " ").trim()

    /**
     * Khóa so sánh để phát hiện câu hỏi trùng: bỏ dấu, chữ thường, bỏ ký tự nhiễu OCR.
     * "Câu 3: Hãy tính" và "Cau 3: Hay tinh" cho cùng một khóa.
     */
    fun key(raw: String): String {
        val folded = Normalizer.normalize(normalize(raw).lowercase(), Normalizer.Form.NFD)
            .replace(diacritics, "")
            .replace('đ', 'd')
        return folded.replace(nonKeyChars, " ").replace(whitespace, " ").trim()
    }
}
