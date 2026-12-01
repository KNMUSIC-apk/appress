package com.knmusic.appress.ai

import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.knmusic.appress.core.AiNotConfiguredException
import com.knmusic.appress.core.AiProvider
import com.knmusic.appress.core.AiServiceException
import kotlinx.coroutines.CancellationException
import java.io.IOException

/**
 * Gemini Flash qua Firebase AI Logic. Không có API key trong APK: Firebase dùng google-services.json
 * và Firebase App Check để giới hạn truy cập (xem README).
 */
class GeminiProvider(private val modelName: String = MODEL) : AiProvider {
    override val name = "Gemini Flash"

    private var model: GenerativeModel? = null

    override suspend fun generate(prompt: String): String {
        val m = model ?: createModel().also { model = it }
        val text = try {
            m.generateContent(prompt).text
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw AiServiceException("Dịch vụ AI lỗi: ${e.message}", e)
        }
        return text ?: throw AiServiceException("Phản hồi AI trống")
    }

    private fun createModel(): GenerativeModel = try {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(modelName)
    } catch (e: Exception) {
        throw AiNotConfiguredException("Firebase AI chưa được cấu hình. Xem README mục Firebase.", e)
    }

    companion object {
        const val MODEL = "gemini-3.5-flash"
    }
}
