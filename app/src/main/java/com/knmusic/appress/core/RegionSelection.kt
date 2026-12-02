package com.knmusic.appress.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Vùng chọn theo tỉ lệ 0..1 của màn hình, nên không phụ thuộc độ phân giải hay hướng xoay. */
data class NormRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

/**
 * Quản lý khung chọn câu hỏi: vẽ mới, kéo để di chuyển, kéo góc để đổi kích thước.
 * Toạ độ đầu vào là pixel của view phủ toàn màn hình.
 */
class RegionSelectionController(
    private val handleRadiusPx: Float = 48f,
    private val minSize: Float = 0.08f,
) {
    private enum class Mode { NONE, NEW, MOVE, RESIZE }

    var rect: NormRect? = null
        private set
    private var mode = Mode.NONE
    private var corner = 0
    // Với NEW là điểm neo; với MOVE là vị trí trước đó của ngón tay.
    private var anchorX = 0f
    private var anchorY = 0f

    fun begin(x: Float, y: Float, viewW: Float, viewH: Float) {
        val nx = (x / viewW).coerceIn(0f, 1f)
        val ny = (y / viewH).coerceIn(0f, 1f)
        val r = rect
        if (r != null) {
            val corners = listOf(r.left to r.top, r.right to r.top, r.right to r.bottom, r.left to r.bottom)
            val hit = corners.indexOfFirst { (cx, cy) ->
                abs(cx * viewW - x) <= handleRadiusPx && abs(cy * viewH - y) <= handleRadiusPx
            }
            if (hit >= 0) {
                mode = Mode.RESIZE
                corner = hit
                return
            }
            if (nx in r.left..r.right && ny in r.top..r.bottom) {
                mode = Mode.MOVE
                anchorX = nx
                anchorY = ny
                return
            }
        }
        mode = Mode.NEW
        anchorX = nx
        anchorY = ny
        rect = NormRect(nx, ny, nx, ny)
    }

    fun drag(x: Float, y: Float, viewW: Float, viewH: Float) {
        val r = rect ?: return
        val nx = (x / viewW).coerceIn(0f, 1f)
        val ny = (y / viewH).coerceIn(0f, 1f)
        rect = when (mode) {
            Mode.NEW -> normalized(anchorX, anchorY, nx, ny)
            Mode.MOVE -> {
                // Giới hạn trong màn hình; neo đi theo phần đã di chuyển thực tế.
                val dx = (nx - anchorX).coerceIn(-r.left, 1f - r.right)
                val dy = (ny - anchorY).coerceIn(-r.top, 1f - r.bottom)
                anchorX += dx
                anchorY += dy
                NormRect(r.left + dx, r.top + dy, r.right + dx, r.bottom + dy)
            }
            Mode.RESIZE -> when (corner) {
                0 -> normalized(nx, ny, r.right, r.bottom)
                1 -> normalized(r.left, ny, nx, r.bottom)
                2 -> normalized(r.left, r.top, nx, ny)
                else -> normalized(nx, r.top, r.right, ny)
            }
            Mode.NONE -> r
        }
    }

    fun end() {
        mode = Mode.NONE
    }

    /** Vùng đủ lớn để xác nhận, hoặc null nếu chỉ là một chạm. */
    fun confirmable(): NormRect? = rect?.takeIf { it.width >= minSize && it.height >= minSize }

    fun reset() {
        rect = null
        mode = Mode.NONE
    }

    private fun normalized(x1: Float, y1: Float, x2: Float, y2: Float) =
        NormRect(min(x1, x2), min(y1, y2), max(x1, x2), max(y1, y2))
}
