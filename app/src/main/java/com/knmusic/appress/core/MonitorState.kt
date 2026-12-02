package com.knmusic.appress.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class MonitorStatus { IDLE, RUNNING, PAUSED }

data class MonitorUiState(
    val status: MonitorStatus = MonitorStatus.IDLE,
    val startedAtMillis: Long? = null,
    val latestQuestion: String? = null,
    val latestAnswer: Answer? = null,
    val solving: Boolean = false,
    /** Đang chụp vùng đã chọn: bong bóng nổi ẩn để không lọt vào ảnh. */
    val capturing: Boolean = false,
    /** Đang chạm vào màn hình: bong bóng nổi cũng ẩn để không chắn điểm chạm. */
    val tapping: Boolean = false,
    /** Nhãn đáp án đang chờ người dùng xác nhận (hoặc đang đếm ngược để tự chạm). */
    val pendingPick: Char? = null,
    val aiMessage: String = "Chưa có yêu cầu AI",
    /** Số đo lần gần nhất, dùng cho màn Hiệu năng. Null khi chưa có số liệu. */
    val lastOcrMs: Long? = null,
    val lastAiMs: Long? = null,
    val lastTotalMs: Long? = null,
)

/** Trạng thái giám sát dùng chung giữa service, overlay và giao diện. */
object MonitorState {
    private val _state = MutableStateFlow(MonitorUiState())
    val state: StateFlow<MonitorUiState> = _state.asStateFlow()

    fun update(transform: (MonitorUiState) -> MonitorUiState) {
        _state.update(transform)
    }
}
