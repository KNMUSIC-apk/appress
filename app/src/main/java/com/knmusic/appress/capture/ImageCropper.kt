package com.knmusic.appress.capture

import android.graphics.Bitmap
import android.media.Image
import com.knmusic.appress.core.NormRect
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/** Cắt đúng vùng đã chọn từ khung RGBA. Chỉ đọc pixel của vùng đó, không tạo bitmap cả màn hình. */
object ImageCropper {
    fun crop(image: Image, rect: NormRect): Bitmap {
        val plane = image.planes[0]
        val left = (rect.left * image.width).roundToInt().coerceIn(0, image.width - 1)
        val top = (rect.top * image.height).roundToInt().coerceIn(0, image.height - 1)
        val right = (rect.right * image.width).roundToInt().coerceIn(left + 1, image.width)
        val bottom = (rect.bottom * image.height).roundToInt().coerceIn(top + 1, image.height)
        val w = right - left
        val h = bottom - top
        val pixels = cropPixels(plane.buffer, plane.rowStride, plane.pixelStride, left, top, w, h)
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    /** Đọc RGBA và đổi sang ARGB cho đúng vùng. Tách riêng để test được trên JVM. */
    internal fun cropPixels(
        buffer: ByteBuffer,
        rowStride: Int,
        pixelStride: Int,
        left: Int,
        top: Int,
        width: Int,
        height: Int,
    ): IntArray {
        val out = IntArray(width * height)
        for (row in 0 until height) {
            val base = (top + row) * rowStride + left * pixelStride
            for (col in 0 until width) {
                val o = base + col * pixelStride
                val r = buffer.get(o).toInt() and 0xFF
                val g = buffer.get(o + 1).toInt() and 0xFF
                val b = buffer.get(o + 2).toInt() and 0xFF
                out[row * width + col] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }
}
