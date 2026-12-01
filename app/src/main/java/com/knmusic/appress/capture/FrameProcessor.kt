package com.knmusic.appress.capture

import android.graphics.Bitmap
import android.media.Image
import com.knmusic.appress.core.FrameSignature

/**
 * Lấy chữ ký nhỏ của mỗi khung hình để phát hiện thay đổi.
 * Chỉ tạo Bitmap khi màn hình đổi đáng kể, để OCR không chạy vô ích.
 */
class FrameProcessor {
    class Frame(val changed: Boolean, val bitmap: Bitmap?)

    private var previous: IntArray? = null

    fun process(image: Image): Frame {
        val signature = sampleSignature(image)
        if (!FrameSignature.isSignificantChange(previous, signature)) return Frame(false, null)
        previous = signature
        return Frame(true, toBitmap(image))
    }

    private fun sampleSignature(image: Image): IntArray {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val grid = FrameSignature.GRID
        val out = IntArray(grid * grid)
        for (gy in 0 until grid) {
            val y = gy * (image.height - 1) / (grid - 1)
            for (gx in 0 until grid) {
                val x = gx * (image.width - 1) / (grid - 1)
                val offset = y * plane.rowStride + x * plane.pixelStride
                val r = buffer.get(offset).toInt() and 0xFF
                val g = buffer.get(offset + 1).toInt() and 0xFF
                val b = buffer.get(offset + 2).toInt() and 0xFF
                out[gy * grid + gx] = (r * 299 + g * 587 + b * 114) / 1000
            }
        }
        return out
    }

    private fun toBitmap(image: Image): Bitmap {
        val plane = image.planes[0]
        val paddedWidth = plane.rowStride / plane.pixelStride
        val padded = Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888)
        plane.buffer.rewind()
        padded.copyPixelsFromBuffer(plane.buffer)
        if (paddedWidth == image.width) return padded
        val cropped = Bitmap.createBitmap(padded, 0, 0, image.width, image.height)
        padded.recycle()
        return cropped
    }
}
