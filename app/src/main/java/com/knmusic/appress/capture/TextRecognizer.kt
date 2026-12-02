package com.knmusic.appress.capture

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.knmusic.appress.core.OcrLine
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Kết quả OCR: văn bản đầy đủ và từng dòng kèm khung bao (toạ độ pixel của ảnh đã đưa vào). */
data class Recognized(val text: String, val lines: List<OcrLine>)

/** OCR cục bộ bằng ML Kit (chữ Latin, đủ cho tiếng Việt có dấu). Không gửi ảnh lên mạng. */
class TextRecognizer {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun recognize(bitmap: Bitmap): Recognized = suspendCancellableCoroutine { cont ->
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { cont.resume(Recognized(it.text, it.toLines())) }
            .addOnFailureListener { cont.resumeWithException(it) }
    }

    private fun Text.toLines(): List<OcrLine> = textBlocks.flatMap { it.lines }.mapNotNull { line ->
        val box = line.boundingBox ?: return@mapNotNull null
        OcrLine(line.text, box.left, box.top, box.right, box.bottom)
    }

    fun close() {
        recognizer.close()
    }
}
