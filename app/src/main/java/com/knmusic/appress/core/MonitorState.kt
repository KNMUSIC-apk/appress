package com.knmusic.appress.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class MonitorStatus { IDLE, RUNNING, PAUSED }

/** Giai đoạn xử lý một câu hỏi, hiện cho người dùng thay cho một dòng chữ chung chung. */
enum class ScanPhase(val label: String) {
    IDLE("Sẵn sàng"),
    CAPTURING("Đang quét vùng"),
    READING("Đang đọc câu hỏi"),
    IMPROVING_OCR("Đang cải thiện OCR"),
    ANALYZING("Đang phân tích câu hỏi"),
    RETRYING("Đang thử model khác"),
    LOW_CONFIDENCE("Độ tin cậy thấp"),
    NEED_CLEARER_SCAN("Cần quét rõ hơn"),
    ANSWER_READY("Đáp án đã sẵn sàng"),
    FAILED("Chưa có đáp án"),
}

data class MonitorUiState(
    val status: MonitorStatus = MonitorStatus.IDLE,
    val startedAtMillis: Long? = null,
    val latestQuestion: String? = null,
    val latestAnswer: Answer? = null,
    val solving: Boolean = false,
    val phase: ScanPhase = ScanPhase.IDLE,
    /** Đang chụp vùng đã chọn: bong bóng nổi ẩn để không lọt vào ảnh. */
    val capturing: Boolean = false,
    /** Đang chạm vào màn hình: bong bóng nổi cũng ẩn để không chắn điểm chạm. */
    val tapping: Boolean = false,
    /** Đang khoanh vùng câu hỏi: ẩn bong bóng nổi để không vướng khi kéo khung. */
    val selecting: Boolean = false,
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
