package com.knmusic.appress.ai

import com.knmusic.appress.core.AiNotConfiguredException
import com.knmusic.appress.core.AiProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Gemini qua REST (generateContent). Key và tên model được đọc lại mỗi lần gọi,
 * nên sửa trong Cài đặt có hiệu lực ngay. Không có key nào trong APK.
 */
class GeminiProvider(
    private val apiKey: () -> String?,
    private val model: () -> String,
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val readTimeoutMs: Int = 15_000,
    private val onLimit: (String?) -> Unit = {},
) : AiProvider {
    override val name = "Gemini"

    override suspend fun generate(prompt: String): String {
        val key = apiKey()?.trim().orEmpty()
        if (key.isEmpty()) throw AiNotConfiguredException("Chưa nhập API key Gemini")
        val modelName = model().trim().removePrefix("models/")
        return withContext(Dispatchers.IO) {
            val reply = httpCall(
                method = "POST",
                url = "$baseUrl/models/$modelName:generateContent",
                headers = mapOf("Content-Type" to "application/json; charset=utf-8", "x-goog-api-key" to key),
                body = requestBody(prompt),
                readTimeoutMs = readTimeoutMs,
            )
            onLimit(limitFrom(reply.headers))
            if (reply.code !in 200..299) throw failureFor(reply, name)
            firstStringField(reply.body, "text")
                ?: throw ProviderFailure(FailureReason.NO_TEXT, "Gemini không trả lời (có thể bị chặn nội dung)")
        }
    }

    private fun requestBody(prompt: String): String =
        """{"contents":[{"parts":[{"text":${jsonString(prompt)}}]}],"generationConfig":{"responseMimeType":"application/json"}}"""

    companion object {
        const val DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        /** Tên model theo tài liệu REST của Google. Đổi trong Cài đặt nếu Google đổi tên. */
        const val DEFAULT_MODEL = "gemini-3.8-flash"
    }
}
