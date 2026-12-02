package com.knmusic.appress.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Chỉ dùng để gửi một cú chạm tới điểm đáp án đã xác định bằng OCR. Không đọc nội dung cửa sổ
 * (canRetrieveWindowContent = false) và không chạm vào màn hình khác khi không có lệnh từ người dùng.
 */
class AutoSelectAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var instance: AutoSelectAccessibilityService? = null

        private const val TAP_MS = 60L
        private const val TAP_TIMEOUT_MS = 3_000L

        val isConnected: Boolean get() = instance != null

        /**
         * Gửi một cú chạm tại (x, y) trên màn hình thật. Trả true khi hệ thống báo đã gửi xong cử chỉ.
         * Trả false khi dịch vụ chưa kết nối, bị hủy, hoặc không có phản hồi trong thời gian chờ.
         * Đây không xác nhận app đích đã nhận cú chạm; chỉ xác nhận cử chỉ được gửi đi.
         */
        suspend fun tap(x: Float, y: Float): Boolean {
            val service = instance ?: return false
            return withContext(Dispatchers.Main) {
                withTimeoutOrNull(TAP_TIMEOUT_MS) {
                    suspendCancellableCoroutine { cont ->
                        val path = Path().apply {
                            moveTo(x, y)
                            lineTo(x + 1f, y)
                        }
                        val gesture = GestureDescription.Builder()
                            .addStroke(GestureDescription.StrokeDescription(path, 0L, TAP_MS))
                            .build()
                        val sent = service.dispatchGesture(
                            gesture,
                            object : AccessibilityService.GestureResultCallback() {
                                override fun onCompleted(gestureDescription: GestureDescription?) {
                                    if (cont.isActive) cont.resume(true)
                                }

                                override fun onCancelled(gestureDescription: GestureDescription?) {
                                    if (cont.isActive) cont.resume(false)
                                }
                            },
                            null,
                        )
                        if (!sent && cont.isActive) cont.resume(false)
                    }
                } ?: false
            }
        }
    }
}
