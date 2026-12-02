package com.knmusic.appress.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Tùy chọn giao diện và tự động trả lời. Không nhạy cảm nên lưu SharedPreferences thường. */
data class UiSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Chỉ số trong danh sách màu nhấn. */
    val accent: Int = 0,
    /** 0 = nhỏ, 1 = vừa, 2 = lớn. */
    val fontStep: Int = 1,
    val autoAnswer: Boolean = true,
)

class UiPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ui_prefs", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<UiSettings> = _state.asStateFlow()

    fun update(transform: (UiSettings) -> UiSettings) {
        val next = transform(_state.value)
        prefs.edit()
            .putInt("theme", next.themeMode.ordinal)
            .putInt("accent", next.accent)
            .putInt("font", next.fontStep)
            .putBoolean("auto_answer", next.autoAnswer)
            .apply()
        _state.value = next
    }

    private fun read() = UiSettings(
        themeMode = ThemeMode.entries.getOrElse(prefs.getInt("theme", 0)) { ThemeMode.SYSTEM },
        accent = prefs.getInt("accent", 0),
        fontStep = prefs.getInt("font", 1),
        autoAnswer = prefs.getBoolean("auto_answer", true),
    )
}
