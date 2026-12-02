package com.knmusic.appress.capture

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.knmusic.appress.core.NormRect
import com.knmusic.appress.core.RegionSelectionController
import kotlin.math.roundToInt

/**
 * Lớp phủ trong suốt để kéo khung quanh câu hỏi. Xác nhận mới trả vùng về; mọi lối thoát đều gỡ lớp phủ
 * trước khi chụp, nên khung và nút không lọt vào ảnh.
 */
class RegionSelectionOverlay(
    private val context: Context,
    private val onConfirm: (NormRect) -> Unit,
    private val onCancel: () -> Unit,
) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private val density = context.resources.displayMetrics.density
    private val controller = RegionSelectionController(handleRadiusPx = dp(24).toFloat())
    private val canvasView = SelectionView()
    private val confirmButton = button("Xác nhận", ACCENT) { confirm() }
    private val root = FrameLayout(context).apply {
        addView(canvasView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        addView(
            label("Kéo để khoanh vùng câu hỏi"),
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
                .apply { topMargin = dp(56) },
        )
        addView(
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(button("Hủy", MUTED) { dismiss(); onCancel() }, spaced())
                addView(button("Chọn lại", MUTED) { controller.reset(); refresh() }, spaced())
                addView(confirmButton, spaced())
            },
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
                .apply { bottomMargin = dp(40) },
        )
    }
    private var shown = false

    fun show() {
        if (shown) return
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            // Không lấy tiêu điểm của app đang mở; phủ cả vùng status bar để toạ độ khớp với màn hình.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        )
        wm.addView(root, params)
        shown = true
        refresh()
    }

    /** Gỡ lớp phủ; gọi nhiều lần vẫn an toàn. */
    fun dismiss() {
        if (!shown) return
        shown = false
        runCatching { wm.removeView(root) }
    }

    private fun confirm() {
        val rect = controller.confirmable() ?: return
        dismiss()
        onConfirm(rect)
    }

    private fun refresh() {
        val ready = controller.confirmable() != null
        confirmButton.isEnabled = ready
        confirmButton.alpha = if (ready) 1f else 0.4f
        canvasView.invalidate()
    }

    private inner class SelectionView : View(context) {
        private val dim = Paint().apply { color = Color.argb(110, 0, 0, 0) }
        private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(2).toFloat()
            color = ACCENT
        }
        private val handle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ACCENT }

        override fun onDraw(canvas: Canvas) {
            val r = controller.rect
            val w = width.toFloat()
            val h = height.toFloat()
            if (r == null) {
                canvas.drawRect(0f, 0f, w, h, dim)
                return
            }
            val l = r.left * w
            val t = r.top * h
            val rr = r.right * w
            val b = r.bottom * h
            canvas.drawRect(0f, 0f, w, t, dim)
            canvas.drawRect(0f, b, w, h, dim)
            canvas.drawRect(0f, t, l, b, dim)
            canvas.drawRect(rr, t, w, b, dim)
            canvas.drawRect(l, t, rr, b, border)
            val radius = dp(7).toFloat()
            listOf(l to t, rr to t, rr to b, l to b).forEach { (x, y) -> canvas.drawCircle(x, y, radius, handle) }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val w = width.toFloat()
            val h = height.toFloat()
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> controller.begin(event.x, event.y, w, h)
                MotionEvent.ACTION_MOVE -> controller.drag(event.x, event.y, w, h)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> controller.end()
            }
            refresh()
            return true
        }
    }

    private fun label(text: String) = TextView(context).apply {
        this.text = text
        textSize = 14f
        setTextColor(Color.WHITE)
        setPadding(dp(14), dp(8), dp(14), dp(8))
        background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(Color.argb(170, 0, 0, 0))
        }
    }

    private fun button(text: String, color: Int, onClick: () -> Unit) = TextView(context).apply {
        this.text = text
        textSize = 15f
        setTypeface(null, Typeface.BOLD)
        setTextColor(if (color == ACCENT) 0xFF14191C.toInt() else Color.WHITE)
        gravity = Gravity.CENTER
        setPadding(dp(18), dp(12), dp(18), dp(12))
        background = GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(color)
        }
        setOnClickListener { onClick() }
    }

    private fun spaced() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT,
    ).apply { leftMargin = dp(8) }

    private fun dp(value: Int): Int = (value * density).roundToInt()

    private companion object {
        const val ACCENT = 0xFFF2C078.toInt()
        const val MUTED = 0xFF3A4A52.toInt()
    }
}
