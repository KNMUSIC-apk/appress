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
import com.knmusic.appress.core.CaptureCadence
import com.knmusic.appress.core.DetectedQuestion
import com.knmusic.appress.core.MonitorState
import com.knmusic.appress.core.MonitorStatus
import com.knmusic.appress.core.SolveResult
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Chụp màn hình qua MediaProjection, chạy OCR khi màn hình đổi, rồi gửi câu hỏi mới cho AI.
 * Mỗi lần bắt đầu cần người dùng cấp quyền lại (yêu cầu của Android).
 */
class ScreenCaptureService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val frames = FrameProcessor()
    private val ocr = TextRecognizer()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var projection: MediaProjection? = null
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var loop: Job? = null
    private var paused = false
    private var cadence = CaptureCadence()
    private var lastQuestionKey: String? = null
    private var solveJob: Job? = null

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            mainHandler.post { stopMonitoring("Phiên chụp màn hình đã kết thúc") }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startMonitoring(intent)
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
            // Chụp ở nửa độ phân giải để giảm bộ nhớ và thời gian OCR.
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
            cadence = CaptureCadence()
            lastQuestionKey = null
            MonitorState.update {
                it.copy(
                    status = MonitorStatus.RUNNING,
                    startedAtMillis = System.currentTimeMillis(),
                    latestQuestion = null,
                    latestAnswer = null,
                    solving = false,
                )
            }
            if (Settings.canDrawOverlays(this)) {
                startService(Intent(this, FloatingOverlayService::class.java))
            }
            loop = scope.launch { runLoop() }
        } catch (e: Exception) {
            Log.e(TAG, "Không thể bắt đầu chụp màn hình", e)
            stopMonitoring("Không thể bắt đầu chụp màn hình")
        }
    }

    private suspend fun runLoop() {
        while (currentCoroutineContext().isActive) {
            if (!paused) {
                try {
                    captureOnce()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Bỏ qua một khung hình lỗi", e)
                }
            }
            delay(cadence.delayMs(SystemClock.elapsedRealtime()))
        }
    }

    /** Chụp một khung; nếu màn hình đổi thì OCR và chuyển văn bản cho việc nhận diện câu hỏi. */
    private suspend fun captureOnce() {
        val image = reader?.acquireLatestImage() ?: return
        val now = SystemClock.elapsedRealtime()
        val frame = try {
            frames.process(image)
        } finally {
            image.close()
        }
        if (!frame.changed) return
        cadence.onChange(now)
        val bitmap = frame.bitmap ?: return
        val ocrStart = SystemClock.elapsedRealtime()
        val text = try {
            ocr.recognize(bitmap)
        } finally {
            bitmap.recycle()
        }
        val ocrMs = SystemClock.elapsedRealtime() - ocrStart
        Log.i(TAG, "OCR $ocrMs ms")
        MonitorState.update { it.copy(lastOcrMs = ocrMs) }
        handleText(text, detectedAt = now)
    }

    private fun handleText(text: String, detectedAt: Long) {
        val question = AppContainer.detector.detect(text) ?: return
        if (!AppContainer.ui.state.value.autoAnswer) {
            MonitorState.update {
                it.copy(latestQuestion = question.stem, latestAnswer = null, aiMessage = "Tự động trả lời đang tắt. Bật lại trong mục Tự động trả lời.")
            }
            return
        }
        if (!AppContainer.providers.hasUsable()) {
            // Không đánh dấu câu này là đã xử lý, để sau khi bật nhà cung cấp vẫn được giải.
            MonitorState.update {
                it.copy(latestQuestion = question.stem, aiMessage = "Chưa bật nhà cung cấp AI nào có API key. Mở Cài đặt để thêm.")
            }
            return
        }
        if (question.fingerprint == lastQuestionKey) return
        lastQuestionKey = question.fingerprint
        // Câu mới thay câu cũ: hủy lời giải đang chờ để đáp án cũ không ghi đè câu mới.
        solveJob?.cancel()
        solveJob = null
        MonitorState.update { it.copy(latestQuestion = question.stem, latestAnswer = null, solving = false) }

        AppContainer.history.find(question.fingerprint)?.let { cached ->
            MonitorState.update { it.copy(latestAnswer = cached, aiMessage = "Lấy từ bộ nhớ đệm") }
            return
        }
        solveJob = scope.launch { solve(question, detectedAt) }
    }

    private suspend fun solve(question: DetectedQuestion, detectedAt: Long) {
        // Chờ chữ ổn định: câu đang hiện dần sẽ bị hủy bởi bản OCR sau, trước khi tốn một lượt AI.
        delay(SETTLE_MS)
        MonitorState.update { it.copy(solving = true) }
        val aiStart = SystemClock.elapsedRealtime()
        val result = AppContainer.ai.solve(question)
        currentCoroutineContext().ensureActive()
        when (result) {
            is SolveResult.Solved -> {
                AppContainer.history.remember(question, result.answer)
                val elapsed = SystemClock.elapsedRealtime() - detectedAt
                val aiMs = SystemClock.elapsedRealtime() - aiStart
                Log.i(TAG, "AI $aiMs ms, tổng $elapsed ms")
                MonitorState.update {
                    it.copy(
                        latestAnswer = result.answer,
                        solving = false,
                        aiMessage = "AI đã trả lời sau $elapsed ms",
                        lastAiMs = aiMs,
                        lastTotalMs = elapsed,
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
                aiMessage = message ?: it.aiMessage,
            )
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseCapture() {
        loop?.cancel()
        loop = null
        solveJob?.cancel()
        solveJob = null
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
            .setContentText(if (paused) "Đã tạm dừng giám sát" else "Đang tìm câu hỏi trên màn hình")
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
        MonitorState.update { it.copy(status = MonitorStatus.IDLE, startedAtMillis = null, solving = false) }
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.knmusic.appress.action.START"
        const val ACTION_PAUSE = "com.knmusic.appress.action.PAUSE"
        const val ACTION_RESUME = "com.knmusic.appress.action.RESUME"
        const val ACTION_STOP = "com.knmusic.appress.action.STOP"

        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_DATA = "projection_data"
        private const val CHANNEL_ID = "monitoring"
        private const val NOTIFICATION_ID = 1001
        private const val TAG = "ScreenCapture"
        private const val SETTLE_MS = 400L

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
