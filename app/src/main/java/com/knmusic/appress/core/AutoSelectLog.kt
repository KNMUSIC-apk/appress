package com.knmusic.appress.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Lịch sử tự chọn đáp án trong bộ nhớ, mới nhất đứng đầu. */
class AutoSelectLog(private val capacity: Int = 50) {
    enum class Outcome(val label: String) {
        TAPPED("Đã gửi cú chạm"),
        TAP_FAILED("Không chạm được"),
        WAITING("Chờ xác nhận"),
        SKIPPED("Bỏ qua"),
        STOPPED("Đã dừng"),
        TEST("Kiểm tra tọa độ"),
    }

    data class Entry(
        val atMillis: Long,
        val question: String,
        val label: Char?,
        val outcome: Outcome,
        val detail: String,
    )

    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries.asStateFlow()

    @Synchronized
    fun add(entry: Entry) {
        _entries.value = (listOf(entry) + _entries.value).take(capacity)
    }
}
