package com.knmusic.appress.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kotlin.math.roundToInt

/** Vẽ một vòng tròn tại điểm chạm dự kiến để kiểm tra tọa độ, rồi tự gỡ. Không nhận chạm, không lấy tiêu điểm. */
object TargetMarker {
    private const val RING_DP = 56
    private const val STROKE_DP = 3
    private const val SHOW_MS = 2_500L
    private const val COLOR = 0xFFF2C078.toInt()

    fun show(context: Context, x: Float, y: Float) {
        val wm = context.getSystemService(WindowManager::class.java)
        val density = context.resources.displayMetrics.density
        val size = (RING_DP * density).roundToInt()
        val ring = View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setStroke((STROKE_DP * density).roundToInt(), COLOR)
            }
        }
        val params = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = (x - size / 2f).roundToInt()
            this.y = (y - size / 2f).roundToInt()
        }
        if (runCatching { wm.addView(ring, params) }.isSuccess) {
            Handler(Looper.getMainLooper()).postDelayed({ runCatching { wm.removeView(ring) } }, SHOW_MS)
        }
    }
}
