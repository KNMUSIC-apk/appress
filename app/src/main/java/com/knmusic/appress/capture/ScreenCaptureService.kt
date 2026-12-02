package com.knmusic.appress.capture

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.knmusic.appress.AppContainer
import com.knmusic.appress.core.DetectedQuestion
import com.knmusic.appress.core.MonitorState
import com.knmusic.appress.core.MonitorStatus
import com.knmusic.appress.core.NormRect
import com.knmusic.appress.core.SolveResult
import com.knmusic.appress.core.TextNormalizer
import com.knmusic.appress.overlay.FloatingOverlayService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/**
 * Giữ phiên MediaProjection. Không quét toàn màn hình: chỉ khi người dùng khoanh vùng câu hỏi và
 * bấm Xác nhận thì mới chụp, cắt đúng vùng đó, OCR rồi gửi AI.
 */
class ScreenCaptureService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val ocr = TextRecognizer()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var projection: MediaProjection? = null
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var paused = false
    private var scanJob: Job? = null
    private var selection: RegionSelectionOverlay? = null

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            mainHandler.post { stopMonitoring("Phiên chụp màn hình đã kết thúc") }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startMonitoring(intent)
            ACTION_SCAN -> startSelection()
            ACTION_PAUSE -> setPaused(true)
            ACTION_RESUME -> setPaused(false)
            ACTION_STOP -> stopMonitoring()
        }
        return START_NOT_STICKY
    }

    private fun startMonitoring(intent: Intent) {
        // Phải gọi startForeground trước khi lấy MediaProjection (Android 14+).
        startForeground(NOTIFICATION_ID, buildNotification(paused = false), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        if (projection != null) return

        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
        val data = intent.projectionData()
        if (resultCode != Activity.RESULT_OK || data == null) {
            stopMonitoring("Thiếu quyền chụp màn hình")
            return
        }

        try {
            val mp = getSystemService(MediaProjectionManager::class.java).getMediaProjection(resultCode, data)
            if (Build.VERSION.SDK_INT >= 34) {
                mp.registerCallback(projectionCallback, mainHandler)
            }
            val metrics = resources.displayMetrics
            // Chụp ở nửa độ phân giải để giảm bộ nhớ khi cắt và OCR.
            val width = (metrics.widthPixels / 2) and 1.inv()
            val height = (metrics.heightPixels / 2) and 1.inv()
            val imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            val virtual = mp.createVirtualDisplay(
                "appress-capture",
                width,
                height,
                metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader.surface,
                null,
                null,
            )
            projection = mp
            reader = imageReader
            display = virtual
            paused = false
            MonitorState.update {
                it.copy(
                    status = MonitorStatus.RUNNING,
                    startedAtMillis = System.currentTimeMillis(),
                    latestQuestion = null,
                    latestAnswer = null,
                    solving = false,
                    aiMessage = "Bấm Chọn vùng câu hỏi để bắt đầu.",
                )
            }
            if (Settings.canDrawOverlays(this)) {
                startService(Intent(this, FloatingOverlayService::class.java))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Không thể bắt đầu chụp màn hình", e)
            stopMonitoring("Không thể bắt đầu chụp màn hình")
        }
    }

    private fun startSelection() {
        if (projection == null) return setMessage("Bấm Bắt đầu realtime trước khi chọn vùng câu hỏi.")
        if (!Settings.canDrawOverlays(this)) return setMessage("Cần quyền hiển thị trên ứng dụng khác để chọn vùng.")
        selection?.dismiss()
        selection = RegionSelectionOverlay(
            context = this,
            onConfirm = { rect ->
                selection = null
                scanRegion(rect)
            },
            onCancel = { selection = null },
        ).also { it.show() }
    }

    /** Vùng mới thay vùng cũ: hủy OCR và AI của lượt trước. */
    private fun scanRegion(rect: NormRect) {
        scanJob?.cancel()
        scanJob = scope.launch {
            try {
                runScan(rect)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Lỗi khi quét vùng", e)
                MonitorState.update { it.copy(capturing = false, solving = false) }
                setMessage("Lỗi khi đọc vùng đã chọn: ${e.message ?: e::class.java.simpleName}")
            }
        }
    }

    private suspend fun runScan(rect: NormRect) {
        val startedAt = SystemClock.elapsedRealtime()
        if (paused) return setMessage("Đang tạm dừng. Bấm Tiếp tục rồi chọn lại vùng.")
        if (!AppContainer.providers.hasUsable()) {
            return setMessage("Chưa bật nhà cung cấp AI nào có API key. Mở Cài đặt để thêm.")
        }
        MonitorState.update {
            it.copy(capturing = true, solving = false, latestAnswer = null, aiMessage = "Đang quét vùng đã chọn…")
        }
        // Đợi lớp chọn vùng biến khỏi màn hình để ảnh không chứa khung chọn.
        delay(OVERLAY_HIDE_MS)
        syncCaptureSize()
        val image = acquireImage()
        MonitorState.update { it.copy(capturing = false) }
        if (image == null) return setMessage("Không lấy được khung hình. Hãy thử lại.")

        val bitmap = try {
            ImageCropper.crop(image, rect)
        } finally {
            image.close()
        }
        MonitorState.update { it.copy(aiMessage = "Đang đọc câu hỏi…") }
        val ocrStart = SystemClock.elapsedRealtime()
        val text = try {
            ocr.recognize(bitmap)
        } finally {
            bitmap.recycle()
        }
        val ocrMs = SystemClock.elapsedRealtime() - ocrStart
        Log.i(TAG, "OCR $ocrMs ms")
        MonitorState.update { it.copy(lastOcrMs = ocrMs) }
        if (text.isBlank()) return setMessage("Không đọc được chữ trong vùng đã chọn. Hãy khoanh sát câu hỏi hơn.")

        // Người dùng đã khoanh vùng, nên nếu không nhận ra cấu trúc câu hỏi thì gửi nguyên văn bản.
        val question = AppContainer.detector.detect(text) ?: DetectedQuestion(TextNormalizer.normalize(text), emptyList())
        answer(question, startedAt)
    }

    private suspend fun answer(question: DetectedQuestion, startedAt: Long) {
        MonitorState.update { it.copy(latestQuestion = question.stem) }
        AppContainer.history.find(question.fingerprint)?.let { cached ->
            MonitorState.update { it.copy(latestAnswer = cached, aiMessage = "Đã có đáp án · lấy từ bộ nhớ đệm") }
            return
        }
        MonitorState.update { it.copy(solving = true, aiMessage = "AI đang suy nghĩ…") }
        val aiStart = SystemClock.elapsedRealtime()
        val result = AppContainer.ai.solve(question)
        // Lượt đã bị thay bằng vùng khác thì không ghi đáp án cũ lên màn hình.
        currentCoroutineContext().ensureActive()
        when (result) {
            is SolveResult.Solved -> {
                AppContainer.history.remember(question, result.answer)
                val aiMs = SystemClock.elapsedRealtime() - aiStart
                val total = SystemClock.elapsedRealtime() - startedAt
                Log.i(TAG, "AI $aiMs ms, tổng $total ms")
                MonitorState.update {
                    it.copy(
                        latestAnswer = result.answer,
                        solving = false,
                        aiMessage = "Đã có đáp án · $total ms",
                        lastAiMs = aiMs,
                        lastTotalMs = total,
                    )
                }
            }
            is SolveResult.Unclear -> MonitorState.update {
                it.copy(latestAnswer = null, solving = false, aiMessage = result.message)
            }
            is SolveResult.Failed -> MonitorState.update {
                it.copy(solving = false, aiMessage = result.message)
            }
        }
    }

    /** Lấy khung mới nhất. ImageReader chỉ nhận khung khi màn hình đổi, nên thử lại trong thời gian ngắn. */
    private suspend fun acquireImage(): Image? {
        repeat(ACQUIRE_TRIES) {
            reader?.acquireLatestImage()?.let { return it }
            delay(ACQUIRE_STEP_MS)
        }
        return null
    }

    /** Khớp kích thước ảnh với hướng màn hình hiện tại (sau khi xoay) để toạ độ vùng chọn đúng. */
    private fun syncCaptureSize() {
        val current = reader ?: return
        val metrics = resources.displayMetrics
        val width = (metrics.widthPixels / 2) and 1.inv()
        val height = (metrics.heightPixels / 2) and 1.inv()
        if (current.width == width && current.height == height) return
        val next = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        display?.resize(width, height, metrics.densityDpi)
        display?.setSurface(next.surface)
        current.close()
        reader = next
    }

    private fun setMessage(text: String) = MonitorState.update { it.copy(aiMessage = text) }

    private fun setPaused(value: Boolean) {
        if (projection == null) return
        paused = value
        MonitorState.update { it.copy(status = if (value) MonitorStatus.PAUSED else MonitorStatus.RUNNING) }
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(value))
    }

    private fun stopMonitoring(message: String? = null) {
        releaseCapture()
        MonitorState.update {
            it.copy(
                status = MonitorStatus.IDLE,
                startedAtMillis = null,
                solving = false,
                capturing = false,
                aiMessage = message ?: it.aiMessage,
            )
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseCapture() {
        selection?.dismiss()
        selection = null
        scanJob?.cancel()
        scanJob = null
        display?.release()
        display = null
        reader?.close()
        reader = null
        projection?.let { mp ->
            if (Build.VERSION.SDK_INT >= 34) mp.unregisterCallback(projectionCallback)
            mp.stop()
        }
        projection = null
    }

    private fun buildNotification(paused: Boolean): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Giám sát màn hình", NotificationManager.IMPORTANCE_LOW)
        )
        val toggleAction = if (paused) ACTION_RESUME else ACTION_PAUSE
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .setContentTitle("AI Solver đang hoạt động")
            .setContentText(if (paused) "Đã tạm dừng" else "Sẵn sàng chọn vùng câu hỏi")
            .setOngoing(true)
            .addAction(0, if (paused) "Tiếp tục" else "Tạm dừng", servicePendingIntent(toggleAction, 1))
            .addAction(0, "Dừng", servicePendingIntent(ACTION_STOP, 2))
            .build()
    }

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            this,
            requestCode,
            Intent(this, ScreenCaptureService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    @Suppress("DEPRECATION")
    private fun Intent.projectionData(): Intent? =
        if (Build.VERSION.SDK_INT >= 33) {
            getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            getParcelableExtra(EXTRA_DATA)
        }

    override fun onDestroy() {
        releaseCapture()
        scope.cancel()
        ocr.close()
        MonitorState.update { it.copy(status = MonitorStatus.IDLE, startedAtMillis = null, solving = false, capturing = false) }
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.knmusic.appress.action.START"
        const val ACTION_SCAN = "com.knmusic.appress.action.SCAN"
        const val ACTION_PAUSE = "com.knmusic.appress.action.PAUSE"
        const val ACTION_RESUME = "com.knmusic.appress.action.RESUME"
        const val ACTION_STOP = "com.knmusic.appress.action.STOP"

        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_DATA = "projection_data"
        private const val CHANNEL_ID = "monitoring"
        private const val NOTIFICATION_ID = 1001
        private const val TAG = "ScreenCapture"
        private const val OVERLAY_HIDE_MS = 200L
        private const val ACQUIRE_TRIES = 10
        private const val ACQUIRE_STEP_MS = 50L

        fun start(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, ScreenCaptureService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_DATA, data)
            ContextCompat.startForegroundService(context, intent)
        }

        fun send(context: Context, action: String) {
            context.startService(Intent(context, ScreenCaptureService::class.java).setAction(action))
        }
    }
}
