package com.knmusic.appress.settings

import android.content.Context
import com.knmusic.appress.core.SelectMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Cài đặt tự chọn đáp án. Mặc định tắt: người dùng phải tự bật. */
data class AutoSelectSettings(
    val enabled: Boolean = false,
    val mode: SelectMode = SelectMode.CONFIRM,
    /** Ngưỡng điểm tin cậy chung, tính bằng phần trăm (chế độ Tự động). */
    val thresholdPercent: Int = 75,
    /** Thời gian đếm ngược trước khi tự chạm (chế độ Tự động), tính bằng ms. */
    val delayMs: Long = 1_000L,
)

/** Lưu cài đặt tự chọn bằng SharedPreferences thường, không chứa dữ liệu nhạy cảm. */
class AutoSelectPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("auto_select", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<AutoSelectSettings> = _state.asStateFlow()

    fun update(transform: (AutoSelectSettings) -> AutoSelectSettings) {
        val next = transform(_state.value)
        prefs.edit()
            .putBoolean("enabled", next.enabled)
            .putString("mode", next.mode.name)
            .putInt("threshold", next.thresholdPercent)
            .putLong("delay", next.delayMs)
            .apply()
        _state.value = next
    }

    private fun read() = AutoSelectSettings(
        enabled = prefs.getBoolean("enabled", false),
        mode = SelectMode.entries.firstOrNull { it.name == prefs.getString("mode", null) } ?: SelectMode.CONFIRM,
        thresholdPercent = prefs.getInt("threshold", 75),
        delayMs = prefs.getLong("delay", 1_000L),
    )
}
