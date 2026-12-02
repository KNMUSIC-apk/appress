package com.knmusic.appress.capture

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer

class ImageCropperTest {
    // Ảnh 3x2 RGBA không đệm: pixelStride 4, rowStride 12. Pixel (x,y) có r=x+10y, g=y, b=x.
    private fun image(): ByteBuffer {
        val buf = ByteBuffer.allocate(12 * 2)
        for (y in 0 until 2) {
            for (x in 0 until 3) {
                buf.put((x + 10 * y).toByte()).put(y.toByte()).put(x.toByte()).put(0xFF.toByte())
            }
        }
        buf.flip()
        return buf
    }

    @Test
    fun cropsOnlyRequestedRegionAndConvertsToArgb() {
        val pixels = ImageCropper.cropPixels(image(), rowStride = 12, pixelStride = 4, left = 1, top = 0, width = 2, height = 2)
        // Pixel (1,0): r=1 g=0 b=1; (2,0): r=2 g=0 b=2; (1,1): r=11 g=1 b=1; (2,1): r=12 g=1 b=2.
        assertEquals(argb(1, 0, 1), pixels[0])
        assertEquals(argb(2, 0, 2), pixels[1])
        assertEquals(argb(11, 1, 1), pixels[2])
        assertEquals(argb(12, 1, 2), pixels[3])
    }

    private fun argb(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}
