package com.knmusic.appress.ai

import com.knmusic.appress.core.AiNotConfiguredException
import com.knmusic.appress.core.AiProvider
import com.knmusic.appress.core.AiServiceException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Gemini qua REST (generateContent). Key và tên model được đọc lại mỗi lần gọi,
 * nên sửa trong Cài đặt có hiệu lực ngay. Không có key nào trong APK.
 */
class GeminiProvider(
    private val apiKey: () -> String?,
    private val model: () -> String,
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val readTimeoutMs: Int = 15_000,
) : AiProvider {
    override val name = "Gemini"

    override suspend fun generate(prompt: String): String {
        val key = apiKey()?.trim().orEmpty()
        if (key.isEmpty()) throw AiNotConfiguredException("Chưa nhập API key Gemini")
        val modelName = model().trim().removePrefix("models/")
        return withContext(Dispatchers.IO) { post(key, modelName, prompt) }
    }

    private fun post(key: String, modelName: String, prompt: String): String {
        val conn = (URL("$baseUrl/models/$modelName:generateContent").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = readTimeoutMs
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("x-goog-api-key", key)
        }
        try {
            conn.outputStream.use { it.write(requestBody(prompt).toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code !in 200..299) throw httpError(code)
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return extractText(body) ?: throw AiServiceException("Gemini không trả lời (có thể bị chặn nội dung)")
        } finally {
            conn.disconnect()
        }
    }

    private fun httpError(code: Int): AiServiceException = AiServiceException(
        when (code) {
            400 -> "Gemini từ chối yêu cầu (400): key hoặc tên model không hợp lệ. Kiểm tra trong Cài đặt."
            401, 403 -> "API key Gemini sai hoặc chưa được phép dùng (mã $code). Kiểm tra key trong Cài đặt."
            404 -> "Không tìm thấy model. Kiểm tra tên model trong Cài đặt."
            429 -> "Gemini hết quota hoặc gửi quá nhanh (429). Thử lại sau."
            else -> "Gemini lỗi HTTP $code"
        }
    )

    private fun requestBody(prompt: String): String =
        """{"contents":[{"parts":[{"text":${jsonString(prompt)}}]}],"generationConfig":{"responseMimeType":"application/json"}}"""

    private fun jsonString(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) when {
            c == '"' -> sb.append("\\\"")
            c == '\\' -> sb.append("\\\\")
            c == '\n' -> sb.append("\\n")
            c == '\r' -> sb.append("\\r")
            c == '\t' -> sb.append("\\t")
            c < ' ' -> sb.append("\\u%04x".format(c.code))
            else -> sb.append(c)
        }
        return sb.append('"').toString()
    }

    /** Lấy chuỗi `"text"` đầu tiên trong phản hồi và giải mã escape JSON. */
    private fun extractText(body: String): String? {
        val raw = TEXT_FIELD.find(body)?.groupValues?.get(1) ?: return null
        return unescape(raw).takeIf { it.isNotBlank() }
    }

    private fun unescape(s: String): String {
        val out = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c != '\\' || i + 1 >= s.length) {
                out.append(c)
                i++
                continue
            }
            when (val n = s[i + 1]) {
                'n' -> out.append('\n')
                't' -> out.append('\t')
                'r' -> out.append('\r')
                'b' -> out.append('\b')
                'f' -> out.append('\u000C')
                'u' -> if (i + 5 < s.length) {
                    out.append(s.substring(i + 2, i + 6).toInt(16).toChar())
                    i += 6
                    continue
                } else {
                    out.append(n)
                }
                else -> out.append(n)
            }
            i += 2
        }
        return out.toString()
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        /** Tên model theo tài liệu REST của Google. Đổi trong Cài đặt nếu Google đổi tên. */
        const val DEFAULT_MODEL = "gemini-3.8-flash"
        private val TEXT_FIELD = Regex("\"text\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
    }
}
