package com.knmusic.appress.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Lưu các câu đã giải trong bộ nhớ: cache theo khóa câu hỏi và danh sách lịch sử, giới hạn kích thước. */
class QuestionHistory(private val capacity: Int = 200) {
    data class Entry(
        val fingerprint: String,
        val question: String,
        val answer: Answer,
        val solvedAtMillis: Long,
    )

    private val solved = LinkedHashMap<String, Entry>()
    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries.asStateFlow()

    @Synchronized
    fun find(fingerprint: String): Answer? = solved[fingerprint]?.answer

    @Synchronized
    fun remember(question: DetectedQuestion, answer: Answer, nowMillis: Long = System.currentTimeMillis()) {
        solved.remove(question.fingerprint)
        solved[question.fingerprint] = Entry(question.fingerprint, question.stem, answer, nowMillis)
        while (solved.size > capacity) {
            solved.remove(solved.keys.first())
        }
        _entries.value = solved.values.reversed()
    }
}
