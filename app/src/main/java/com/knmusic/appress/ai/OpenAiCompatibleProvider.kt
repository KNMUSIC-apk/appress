package com.knmusic.appress.ai

import com.knmusic.appress.core.AiNotConfiguredException
import com.knmusic.appress.core.AiProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Nhà cung cấp dùng API tương thích OpenAI (`/chat/completions`): OpenAI, Groq, OpenRouter, Mistral.
 * Key, model đọc lại mỗi lần gọi.
 */
class OpenAiCompatibleProvider(
    private val id: ProviderId,
    private val apiKey: () -> String?,
    private val model: () -> String,
    private val baseUrl: String = id.baseUrl,
    private val readTimeoutMs: Int = 15_000,
    private val onLimit: (String?) -> Unit = {},
) : AiProvider {
    override val name = id.label

    override suspend fun generate(prompt: String): String {
        val key = apiKey()?.trim().orEmpty()
        if (key.isEmpty()) throw AiNotConfiguredException("Chưa nhập API key ${id.label}")
        val body = """{"model":${jsonString(model().trim())},"messages":[{"role":"user","content":${jsonString(prompt)}}]}"""
        return withContext(Dispatchers.IO) {
            val reply = httpCall(
                method = "POST",
                url = "$baseUrl/chat/completions",
                headers = mapOf("Content-Type" to "application/json", "Authorization" to "Bearer $key"),
                body = body,
                readTimeoutMs = readTimeoutMs,
            )
            onLimit(limitFrom(reply.headers))
            if (reply.code !in 200..299) throw failureFor(reply, name)
            firstStringField(reply.body, "content")
                ?: throw ProviderFailure(FailureReason.NO_TEXT, "$name không trả lời (có thể bị chặn nội dung)")
        }
    }
}
