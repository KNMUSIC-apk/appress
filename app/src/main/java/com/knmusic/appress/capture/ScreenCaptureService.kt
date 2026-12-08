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
import android.graphics.Bitmap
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
import com.knmusic.appress.accessibility.AutoSelectAccessibilityService
import com.knmusic.appress.core.Answer
import com.knmusic.appress.core.AutoSelectLog
import com.knmusic.appress.core.AutoSelectLog.Outcome
import com.knmusic.appress.core.AutoSelectPolicy
import com.knmusic.appress.core.CaptureFrame
import com.knmusic.appress.core.DetectedQuestion
import com.knmusic.appress.core.MatchResult
import com.knmusic.appress.core.MonitorState
import com.knmusic.appress.core.MonitorStatus
import com.knmusic.appress.core.NormRect
import com.knmusic.appress.core.OcrLine
import com.knmusic.appress.core.OptionMatcher
import com.knmusic.appress.core.PickAction
import com.knmusic.appress.core.ScanPhase
import com.knmusic.appress.core.SelectMode
import com.knmusic.appress.core.SolveResult
import com.knmusic.appress.core.TapTarget
import com.knmusic.appress.core.TextNormalizer
import com.knmusic.appress.overlay.FloatingOverlayService
import com.knmusic.appress.overlay.TargetMarker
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
 * bấm Xác nhận thì mới chụp, cắt đúng vùng đó, OCR rồi gửi AI. Tự chọn đáp án chỉ chạy khi người dùng bật.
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

    /** Đáp án đã khớp với một dòng trên màn hình, chờ xác nhận hoặc đang đếm ngược để tự chạm. */
    private class PendingPick(val question: DetectedQuestion, val target: TapTarget, val frame: CaptureFrame)
    private var pick: PendingPick? = null
    private var pickJob: Job? = null

    /** Câu hỏi gần nhất, để nút Thử lại AI gọi lại mô hình mà không cần quét lại màn hình. */
    private var lastQuestion: DetectedQuestion? = null

    /** Lần chạm gần nhất (khóa câu hỏi và thời điểm), để không chạm lặp cùng một câu. */
    private var lastTap: Pair<String, Long>? = null

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            mainHandler.post { stopMonitoring("Phiên chụp màn hình đã kết thúc") }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startMonitoring(intent)
            ACTION_SCAN -> startSelection(test = false)
            ACTION_TEST_SCAN -> startSelection(test = true)
            ACTION_PAUSE -> setPaused(true)
            ACTION_RESUME -> setPaused(false)
            ACTION_CONFIRM_PICK -> confirmPick()
            ACTION_RETRY -> retryAnswer()
            ACTION_AUTO_STOP -> stopAutoSelect()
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
                    phase = ScanPhase.IDLE,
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

    private fun startSelection(test: Boolean) {
        if (projection == null) return setMessage("Bấm Bắt đầu realtime trước khi chọn vùng câu hỏi.")
        if (!Settings.canDrawOverlays(this)) return setMessage("Cần quyền hiển thị trên ứng dụng khác để chọn vùng.")
        selection?.dismiss()
        MonitorState.update { it.copy(selecting = true) }
        selection = RegionSelectionOverlay(
            context = this,
            onConfirm = { rect ->
                selection = null
                MonitorState.update { it.copy(selecting = false) }
                scanRegion(rect, test)
            },
            onCancel = {
                selection = null
                MonitorState.update { it.copy(selecting = false) }
            },
        ).also { it.show() }
    }

    /** Vùng mới thay vùng cũ: hủy OCR, AI và đáp án đang chờ của lượt trước. */
    private fun scanRegion(rect: NormRect, test: Boolean) {
        cancelPick()
        scanJob?.cancel()
        scanJob = scope.launch {
            try {
                runScan(rect, test)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Lỗi khi quét vùng", e)
                endScan(ScanPhase.FAILED, "Lỗi khi đọc vùng đã chọn: ${e.message ?: e::class.java.simpleName}")
            }
        }
    }

    private suspend fun runScan(rect: NormRect, test: Boolean) {
        val startedAt = SystemClock.elapsedRealtime()
        if (paused) return endScan(ScanPhase.FAILED, "Đang tạm dừng. Bấm Tiếp tục rồi chọn lại vùng.")
        if (!AppContainer.providers.hasUsable()) {
            return endScan(ScanPhase.FAILED, "Chưa bật nhà cung cấp AI nào có API key. Mở Cài đặt để thêm.")
        }
        MonitorState.update {
            it.copy(
                capturing = true,
                solving = false,
                latestAnswer = null,
                phase = ScanPhase.CAPTURING,
                aiMessage = "Đang quét vùng đã chọn…",
            )
        }
        // Đợi lớp chọn vùng biến khỏi màn hình để ảnh không chứa khung chọn.
        delay(OVERLAY_HIDE_MS)
        syncCaptureSize()
        val image = acquireImage()
        MonitorState.update { it.copy(capturing = false) }
        if (image == null) return endScan(ScanPhase.FAILED, "Không lấy được khung hình. Hãy thử lại.")

        val bitmap = try {
            ImageCropper.crop(image, rect)
        } finally {
            image.close()
        }
        val recognized = try {
            recognize(bitmap)
        } finally {
            bitmap.recycle()
        }
        if (recognized.text.isBlank()) {
            return endScan(ScanPhase.NEED_CLEARER_SCAN, "Không đọc được chữ trong vùng đã chọn. Hãy khoanh sát câu hỏi hơn.")
        }

        // Người dùng đã khoanh vùng, nên nếu không nhận ra cấu trúc câu hỏi thì gửi nguyên văn bản.
        val question = AppContainer.detector.detect(recognized.text)
            ?: DetectedQuestion(TextNormalizer.normalize(recognized.text), emptyList())
        // Toạ độ OCR thuộc đúng ảnh đã đưa vào OCR (có thể đã phóng to), nên dùng kích thước của ảnh đó.
        val metrics = resources.displayMetrics
        val frame = CaptureFrame(recognized.inputWidth, recognized.inputHeight, rect, metrics.widthPixels, metrics.heightPixels)
        val solved = answer(question, startedAt) ?: return
        offerPick(question, solved, recognized.lines, frame, test)
    }

    /** OCR; nếu không đọc được chữ thì thử lại một lần với ảnh phóng to 2×, vì chữ nhỏ thường đọc được khi to hơn. */
    private suspend fun recognize(bitmap: Bitmap): Recognized {
        MonitorState.update { it.copy(phase = ScanPhase.READING, aiMessage = "Đang đọc câu hỏi…") }
        val start = SystemClock.elapsedRealtime()
        var recognized = ocr.recognize(bitmap)
        if (recognized.text.isBlank()) {
            MonitorState.update { it.copy(phase = ScanPhase.IMPROVING_OCR, aiMessage = "Đang cải thiện OCR…") }
            val big = Bitmap.createScaledBitmap(bitmap, bitmap.width * 2, bitmap.height * 2, true)
            recognized = try {
                ocr.recognize(big)
            } finally {
                big.recycle()
            }
        }
        val ocrMs = SystemClock.elapsedRealtime() - start
        Log.i(TAG, "OCR $ocrMs ms")
        MonitorState.update { it.copy(lastOcrMs = ocrMs) }
        return recognized
    }

    /** Gọi AI cho câu hỏi và cập nhật phase. Trả về đáp án để khớp với màn hình, hoặc null khi không có đáp án dùng được. */
    private suspend fun answer(question: DetectedQuestion, startedAt: Long): Answer? {
        lastQuestion = question
        MonitorState.update { it.copy(latestQuestion = question.stem, latestAnswer = null, phase = ScanPhase.ANALYZING) }
        AppContainer.history.find(question.fingerprint)?.let { cached ->
            MonitorState.update {
                it.copy(latestAnswer = cached, phase = ScanPhase.ANSWER_READY, aiMessage = "Đã có đáp án · lấy từ bộ nhớ đệm")
            }
            return cached
        }
        MonitorState.update { it.copy(solving = true, aiMessage = "AI đang suy nghĩ…") }
        val aiStart = SystemClock.elapsedRealtime()
        val result = AppContainer.ai.solve(question) {
            MonitorState.update { it.copy(phase = ScanPhase.RETRYING, aiMessage = "AI chưa chắc, đang thử model khác…") }
        }
        // Lượt đã bị thay bằng vùng khác thì không ghi đáp án cũ lên màn hình.
        currentCoroutineContext().ensureActive()
        return when (result) {
            is SolveResult.Solved -> {
                val found = result.answer
                val aiMs = SystemClock.elapsedRealtime() - aiStart
                val total = SystemClock.elapsedRealtime() - startedAt
                Log.i(TAG, "AI $aiMs ms, tổng $total ms")
                // Đáp án độ tin cậy thấp vẫn hiện nhưng không lưu bộ nhớ đệm, để lần sau còn được thử lại.
                val low = found.lowConfidence
                if (!low) AppContainer.history.remember(question, found)
                MonitorState.update {
                    it.copy(
                        latestAnswer = found,
                        solving = false,
                        phase = if (low) ScanPhase.LOW_CONFIDENCE else ScanPhase.ANSWER_READY,
                        aiMessage = if (low) {
                            "Độ tin cậy ${percent(found.confidence)}: đáp án có thể sai. Bấm Thử lại AI hoặc quét lại vùng."
                        } else {
                            "Đã có đáp án · $total ms"
                        },
                        lastAiMs = aiMs,
                        lastTotalMs = total,
                    )
                }
                found
            }
            is SolveResult.Unclear -> {
                val (phase, text) = if (result.needsScan) {
                    val lacking = question.missingLabels.takeIf { it.isNotEmpty() }
                        ?.let { " Ảnh chụp thiếu lựa chọn ${it.joinToString(", ")}." }.orEmpty()
                    ScanPhase.NEED_CLEARER_SCAN to
                        "AI chưa đủ thông tin: ${result.message.trimEnd('.')}.$lacking Hãy quét lại vùng rõ hơn."
                } else {
                    ScanPhase.FAILED to "AI chưa trả lời được: ${result.message.trimEnd('.')}. Bấm Thử lại AI."
                }
                MonitorState.update { it.copy(latestAnswer = null, solving = false, phase = phase, aiMessage = text) }
                null
            }
            is SolveResult.Failed -> {
                MonitorState.update {
                    it.copy(
                        latestAnswer = null,
                        solving = false,
                        phase = ScanPhase.FAILED,
                        aiMessage = "${result.message}. Bấm Thử lại AI.",
                    )
                }
                null
            }
        }
    }

    /** Thử lại AI cho câu vừa đọc. Không đọc lại màn hình và không tự chạm, vì màn hình có thể đã đổi. */
    private fun retryAnswer() {
        val question = lastQuestion ?: return setMessage("Chưa có câu hỏi nào để thử lại. Bấm Chọn vùng câu hỏi.")
        cancelPick()
        scanJob?.cancel()
        scanJob = scope.launch {
            try {
                answer(question, SystemClock.elapsedRealtime())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Lỗi khi thử lại AI", e)
                endScan(ScanPhase.FAILED, "Lỗi khi thử lại AI: ${e.message ?: e::class.java.simpleName}")
            }
        }
    }

    /** Kết thúc một lượt quét với phase rõ ràng, để lượt sau bắt đầu từ trạng thái sạch. */
    private fun endScan(phase: ScanPhase, text: String) {
        MonitorState.update { it.copy(phase = phase, capturing = false, solving = false, aiMessage = text) }
    }

    /**
     * Khớp đáp án với dòng OCR trên màn hình, rồi quyết định: chỉ hiển thị, hỏi lại, hay đếm ngược tự chạm.
     * Mọi nhánh đều bỏ qua khi không khớp chắc chắn, không bao giờ chạm khi chưa khớp.
     */
    private fun offerPick(question: DetectedQuestion, answer: Answer, lines: List<OcrLine>, frame: CaptureFrame, test: Boolean) {
        val label = answer.answer.firstOrNull() ?: return
        val target = when (val match = OptionMatcher.match(answer, question, lines, frame)) {
            is MatchResult.Rejected -> {
                logAuto(question.stem, label, Outcome.SKIPPED, match.reason)
                if (test) setMessage("Không xác định được vị trí đáp án $label: ${match.reason}")
                return
            }
            is MatchResult.Found -> match.target
        }

        if (test) {
            if (Settings.canDrawOverlays(this)) TargetMarker.show(this, target.x, target.y)
            logAuto(
                question.stem, label, Outcome.TEST,
                "Điểm dự kiến (${target.x.toInt()}, ${target.y.toInt()}), độ khớp ${percent(target.score)}. Không chạm.",
            )
            setMessage("Đã đánh dấu vị trí đáp án $label. Không chạm vào màn hình.")
            return
        }

        val s = AppContainer.autoSelect.state.value
        if (!s.enabled || s.mode == SelectMode.MANUAL) return
        if (!AutoSelectAccessibilityService.isConnected) {
            logAuto(question.stem, label, Outcome.SKIPPED, "Chưa bật dịch vụ trợ năng")
            setMessage("Auto Select chưa có quyền trợ năng nên không chạm đáp án $label.")
            return
        }

        val score = AutoSelectPolicy.score(answer, target)
        val action = AutoSelectPolicy.decide(s.mode, score, s.thresholdPercent / 100.0)
        if (action == PickAction.NONE) return
        val pending = PendingPick(question, target, frame)
        pick = pending
        MonitorState.update { it.copy(pendingPick = label) }
        if (action == PickAction.ASK) {
            logAuto(question.stem, label, Outcome.WAITING, "Điểm ${percent(score)}: chờ bạn xác nhận")
            setMessage("Đáp án $label. Bấm Chọn đáp án $label để chạm.")
            return
        }
        val wait = if (s.delayMs == 0L) "ngay" else "sau ${s.delayMs / 1000} giây"
        setMessage("Sẽ tự chọn đáp án $label $wait. Bấm Dừng tự chọn để hủy.")
        pickJob = scope.launch {
            delay(s.delayMs)
            performPick(pending)
        }
    }

    private fun confirmPick() {
        val p = pick ?: return setMessage("Không có đáp án nào đang chờ chọn.")
        pickJob?.cancel()
        pickJob = scope.launch { performPick(p) }
    }

    /**
     * Chạm đáp án sau khi kiểm tra lại mọi điều kiện: Auto Select còn bật, màn hình chưa xoay,
     * dịch vụ còn kết nối, không chạm lặp. Chỉ báo thành công khi hệ thống đã gửi xong cử chỉ.
     */
    private suspend fun performPick(p: PendingPick) {
        pick = null
        MonitorState.update { it.copy(pendingPick = null) }
        val label = p.target.label
        val x = p.target.x.toInt()
        val y = p.target.y.toInt()
        fun fail(detail: String) {
            logAuto(p.question.stem, label, Outcome.TAP_FAILED, detail)
            setMessage(detail)
        }

        if (!AppContainer.autoSelect.state.value.enabled) {
            logAuto(p.question.stem, label, Outcome.STOPPED, "Auto Select đã tắt")
            return
        }
        val now = System.currentTimeMillis()
        lastTap?.let { (fingerprint, at) ->
            if (fingerprint == p.question.fingerprint && now - at < DUPLICATE_TAP_MS) {
                logAuto(p.question.stem, label, Outcome.SKIPPED, "Vừa chạm câu này, bỏ qua để tránh chạm lặp")
                return
            }
        }
        val metrics = resources.displayMetrics
        if (metrics.widthPixels != p.frame.screenWidth || metrics.heightPixels != p.frame.screenHeight) {
            fail("Màn hình đã xoay hoặc đổi kích thước. Hãy quét lại câu hỏi.")
            return
        }
        if (!AutoSelectAccessibilityService.isConnected) {
            fail("Dịch vụ trợ năng đã ngắt. Không chạm được đáp án $label.")
            return
        }

        MonitorState.update { it.copy(tapping = true) }
        val sent = try {
            AutoSelectAccessibilityService.tap(p.target.x, p.target.y)
        } finally {
            MonitorState.update { it.copy(tapping = false) }
        }
        if (sent) {
            lastTap = p.question.fingerprint to System.currentTimeMillis()
            logAuto(p.question.stem, label, Outcome.TAPPED, "Đã gửi cú chạm tới ($x, $y). Không kiểm tra được app có nhận không.")
            setMessage("Đã gửi cú chạm tới đáp án $label.")
        } else {
            fail("Không chạm được đáp án $label. Hãy chọn thủ công.")
        }
    }

    /** Hủy đáp án đang chờ hoặc đang đếm ngược. Không ảnh hưởng đến lần chạm đang gửi dở. */
    private fun cancelPick() {
        pickJob?.cancel()
        pickJob = null
        pick = null
        MonitorState.update { it.copy(pendingPick = null) }
    }

    /** Dừng khẩn cấp: hủy mọi đáp án đang chờ rồi tắt Auto Select. Không cần phiên chụp đang chạy. */
    private fun stopAutoSelect() {
        cancelPick()
        AppContainer.autoSelect.update { it.copy(enabled = false) }
        logAuto("", null, Outcome.STOPPED, "Đã tắt Auto Select")
        if (projection != null) setMessage("Đã dừng tự chọn đáp án.") else stopSelf()
    }

    private fun logAuto(stem: String, label: Char?, outcome: Outcome, detail: String) {
        AppContainer.autoLog.add(AutoSelectLog.Entry(System.currentTimeMillis(), stem, label, outcome, detail))
    }

    private fun percent(value: Double) = "${(value * 100).toInt()}%"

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
                phase = ScanPhase.IDLE,
                aiMessage = message ?: it.aiMessage,
            )
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseCapture() {
        cancelPick()
        lastQuestion = null
        selection?.dismiss()
        selection = null
        MonitorState.update { it.copy(selecting = false) }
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
        const val ACTION_TEST_SCAN = "com.knmusic.appress.action.TEST_SCAN"
        const val ACTION_CONFIRM_PICK = "com.knmusic.appress.action.CONFIRM_PICK"
        const val ACTION_RETRY = "com.knmusic.appress.action.RETRY"
        const val ACTION_AUTO_STOP = "com.knmusic.appress.action.AUTO_STOP"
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
        private const val DUPLICATE_TAP_MS = 10_000L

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
