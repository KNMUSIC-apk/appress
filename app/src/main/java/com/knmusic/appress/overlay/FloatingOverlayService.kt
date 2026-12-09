package com.knmusic.appress.overlay

import android.animation.TimeInterpolator
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import com.knmusic.appress.core.MonitorState
import com.knmusic.appress.core.MonitorStatus
import com.knmusic.appress.core.ScanPhase
import com.knmusic.appress.capture.ScreenCaptureService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Bong bóng nổi hiển thị đáp án trên ứng dụng khác. Đọc trạng thái từ [MonitorState].
 * Cần quyền SYSTEM_ALERT_WINDOW; nếu chưa cấp thì service tự dừng.
 */
class FloatingOverlayService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val easeOut: TimeInterpolator = PathInterpolator(0.23f, 1f, 0.32f, 1f)

    private var attached = false
    private lateinit var windowManager: WindowManager
    private lateinit var params: WindowManager.LayoutParams
    private lateinit var root: LinearLayout
    private lateinit var panel: LinearLayout
    private lateinit var bubble: TextView
    private lateinit var statusView: TextView
    private lateinit var questionView: TextView
    private lateinit var answerView: TextView
    private lateinit var explanationView: TextView
    private lateinit var pauseButton: TextView
    private lateinit var pickButton: TextView
    private lateinit var stopAutoButton: TextView
    private lateinit var retryRow: LinearLayout
    private lateinit var hintView: TextView
    private var lastStatus = MonitorStatus.IDLE

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        windowManager = getSystemService(WindowManager::class.java)
        buildViews()
        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = dp(120)
        }
        windowManager.addView(root, params)
        attached = true

        bubble.alpha = 0f
        bubble.scaleX = 0.9f
        bubble.scaleY = 0.9f
        bubble.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(ENTER_MS).setInterpolator(easeOut).start()

        MonitorState.state.onEach { render(it) }.launchIn(scope)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    override fun onDestroy() {
        scope.cancel()
        if (attached) {
            runCatching { windowManager.removeView(root) }
            attached = false
        }
        super.onDestroy()
    }

    private fun render(state: com.knmusic.appress.core.MonitorUiState) {
        if (!attached) return
        lastStatus = state.status
        // Ẩn bong bóng khi đang chụp để không lọt vào ảnh vùng câu hỏi.
        root.visibility = if (state.capturing || state.tapping || state.selecting) View.INVISIBLE else View.VISIBLE
        renderBubble(state, expanded = panel.visibility == View.VISIBLE)
        statusView.text = when {
            state.capturing -> "Đang quét vùng…"
            state.tapping -> "Đang chạm đáp án…"
            state.status == MonitorStatus.PAUSED -> "Tạm dừng"
            state.status == MonitorStatus.IDLE -> "Đã dừng"
            state.phase != ScanPhase.IDLE -> state.phase.label
            else -> "Sẵn sàng"
        }
        questionView.text = state.latestQuestion ?: "Đang chờ câu hỏi…"
        answerView.text = state.latestAnswer?.answer ?: if (state.solving) "…" else "—"
        explanationView.text = when (state.phase) {
            // Trạng thái cần người dùng xử lý: hiện lý do cụ thể và việc nên làm tiếp.
            ScanPhase.LOW_CONFIDENCE, ScanPhase.NEED_CLEARER_SCAN, ScanPhase.FAILED -> state.aiMessage
            else -> state.latestAnswer?.explanation ?: state.aiMessage
        }
        retryRow.visibility = if (state.phase in RECOVERY_PHASES) View.VISIBLE else View.GONE
        pauseButton.text = if (state.status == MonitorStatus.PAUSED) "Tiếp tục" else "Tạm dừng"
        state.pendingPick?.let { pickButton.text = "Chọn đáp án $it" }
        pickButton.visibility = if (state.pendingPick != null) View.VISIBLE else View.GONE
        if (state.status == MonitorStatus.IDLE) stopSelf()
    }

    private fun buildViews() {
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        bubble = TextView(this).apply {
            text = "AI"
            gravity = Gravity.CENTER
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(COLOR_BUBBLE_TEXT)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(COLOR_BUBBLE_BG)
            }
            layoutParams = LinearLayout.LayoutParams(dp(52), dp(52))
            setOnTouchListener(DragAndTapListener())
        }
        root.addView(bubble)
        // Đáp án dài (câu hỏi tự luận) không vừa bong bóng: hiện ở ô này khi đang thu gọn.
        hintView = label(13f, COLOR_TEXT).apply {
            maxLines = 3
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(COLOR_SURFACE)
            }
            visibility = View.GONE
        }
        root.addView(hintView, LinearLayout.LayoutParams(dp(220), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(6)
        })

        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(COLOR_SURFACE)
            }
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(dp(300), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8)
            }
        }
        statusView = label(11f, COLOR_MUTED)
        questionView = label(13f, COLOR_MUTED).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }
        answerView = label(40f, COLOR_ACCENT, bold = true).apply { setPadding(0, dp(6), 0, dp(6)) }
        explanationView = label(14f, COLOR_TEXT).apply { maxLines = 5; ellipsize = android.text.TextUtils.TruncateAt.END }
        panel.addView(statusView)
        panel.addView(questionView)
        panel.addView(answerView)
        panel.addView(explanationView)
        retryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
        }
        retryRow.addView(action("Thử lại AI") { ScreenCaptureService.send(this, ScreenCaptureService.ACTION_RETRY) })
        retryRow.addView(action("Quét lại vùng") { ScreenCaptureService.send(this, ScreenCaptureService.ACTION_SCAN) })
        panel.addView(
            retryRow,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            },
        )
        panel.addView(
            primary("Chọn vùng câu hỏi") { ScreenCaptureService.send(this, ScreenCaptureService.ACTION_SCAN) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            },
        )
        pickButton = primary("Chọn đáp án") { ScreenCaptureService.send(this, ScreenCaptureService.ACTION_CONFIRM_PICK) }
        pickButton.visibility = View.GONE
        panel.addView(
            pickButton,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8)
            },
        )
        // Dừng khẩn cấp: hủy đáp án đang chờ và tắt tự chọn. Luôn hiện để bấm được bất cứ lúc nào.
        stopAutoButton = action("Dừng tự chọn") { ScreenCaptureService.send(this, ScreenCaptureService.ACTION_AUTO_STOP) }
        panel.addView(stopAutoButton)

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        pauseButton = action("Tạm dừng") {
            ScreenCaptureService.send(
                this,
                if (lastStatus == MonitorStatus.PAUSED) ScreenCaptureService.ACTION_RESUME else ScreenCaptureService.ACTION_PAUSE,
            )
        }
        controls.addView(pauseButton)
        controls.addView(action("Dừng") { ScreenCaptureService.send(this, ScreenCaptureService.ACTION_STOP) })
        controls.addView(action("Đóng") { stopSelf() })
        panel.addView(controls)
        root.addView(panel)
    }

    private fun label(size: Float, color: Int, bold: Boolean = false): TextView = TextView(this).apply {
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(null, Typeface.BOLD)
    }

    private fun primary(text: String, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        gravity = Gravity.CENTER
        textSize = 15f
        setTypeface(null, Typeface.BOLD)
        setTextColor(COLOR_BUBBLE_TEXT)
        setPadding(dp(12), dp(12), dp(12), dp(12))
        background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(COLOR_ACCENT)
        }
        setOnClickListener { onClick() }
    }

    private fun action(text: String, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        textSize = 13f
        setTextColor(COLOR_ACCENT)
        setPadding(dp(10), dp(6), dp(10), dp(6))
        setOnClickListener { onClick() }
    }

    /** Khi thu gọn, bong bóng hiện đáp án ngắn (kèm ? nếu độ tin cậy thấp) để không cần mở panel. */
    private fun renderBubble(state: com.knmusic.appress.core.MonitorUiState, expanded: Boolean) {
        val answer = state.latestAnswer
        bubble.text = answer?.takeIf { it.answer.length <= 2 }
            ?.let { if (it.lowConfidence) "${it.answer}?" else it.answer }
            ?: "AI"
        hintView.text = answer?.let { if (it.lowConfidence) "${it.answer} (độ tin cậy thấp)" else it.answer }
        hintView.visibility = if (!expanded && answer != null && answer.answer.length > 2) View.VISIBLE else View.GONE
    }

    private fun togglePanel() {
        val expanding = panel.visibility != View.VISIBLE
        renderBubble(MonitorState.state.value, expanded = expanding)
        if (panel.visibility == View.VISIBLE) {
            panel.animate().alpha(0f).scaleX(0.96f).scaleY(0.96f).setDuration(ENTER_MS).setInterpolator(easeOut)
                .withEndAction { panel.visibility = View.GONE }
                .start()
        } else {
            panel.pivotX = 0f
            panel.pivotY = 0f
            panel.alpha = 0f
            panel.scaleX = 0.96f
            panel.scaleY = 0.96f
            panel.visibility = View.VISIBLE
            panel.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(ENTER_MS).setInterpolator(easeOut).start()
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    /** Kéo bong bóng để di chuyển; chạm nhẹ (không kéo) để mở hoặc thu panel. */
    private inner class DragAndTapListener : View.OnTouchListener {
        private var downRawX = 0f
        private var downRawY = 0f
        private var startX = 0
        private var startY = 0
        private var moved = false

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!moved && hypot(dx, dy) > TAP_SLOP_PX) moved = true
                    if (moved) {
                        params.x = startX + dx.roundToInt()
                        params.y = startY + dy.roundToInt()
                        windowManager.updateViewLayout(root, params)
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved) togglePanel()
            }
            return true
        }
    }

    private companion object {
        const val ENTER_MS = 180L
        const val TAP_SLOP_PX = 16f
        val RECOVERY_PHASES = setOf(ScanPhase.LOW_CONFIDENCE, ScanPhase.NEED_CLEARER_SCAN, ScanPhase.FAILED)
        val COLOR_ACCENT = 0xFFF2C078.toInt()
        // Bong bóng AI bán trong suốt; chữ trên bong bóng vẫn đặc để đọc rõ.
        val COLOR_BUBBLE_BG = 0x99F2C078.toInt()
        // Nền panel bán trong suốt (alpha ~60%) để không che nội dung app bên dưới.
        val COLOR_SURFACE = 0x991B2428.toInt()
        val COLOR_TEXT = 0xFFF2F5F6.toInt()
        val COLOR_MUTED = 0xFF9AA8AE.toInt()
        val COLOR_BUBBLE_TEXT = 0xFF14191C.toInt()
    }
}
