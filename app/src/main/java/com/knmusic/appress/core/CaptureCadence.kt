package com.knmusic.appress.core

/**
 * Nhịp chụp: nhanh ngay sau khi màn hình đổi (câu hỏi đang hiện), chậm khi yên.
 * Thuần Kotlin, thời gian truyền vào từ ngoài nên test được trên JVM.
 */
class CaptureCadence(
    private val fastMs: Long = 250L,
    private val idleMs: Long = 500L,
    private val fastWindowMs: Long = 2_000L,
) {
    private var lastChangeAt: Long? = null

    fun onChange(now: Long) {
        lastChangeAt = now
    }

    /** Khoảng chờ trước khi chụp khung kế tiếp. */
    fun delayMs(now: Long): Long {
        val changedAt = lastChangeAt ?: return idleMs
        return if (now - changedAt < fastWindowMs) fastMs else idleMs
    }
}
