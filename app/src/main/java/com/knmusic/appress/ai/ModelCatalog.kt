package com.knmusic.appress.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Lấy danh sách model thật từ nhà cung cấp, để người dùng chọn thay vì tự gõ tên model. */
object ModelCatalog {
    suspend fun fetch(id: ProviderId, apiKey: String): List<String> = withContext(Dispatchers.IO) {
        val isGemini = id == ProviderId.GEMINI
        val headers = if (isGemini) {
            mapOf("x-goog-api-key" to apiKey)
        } else {
            mapOf("Authorization" to "Bearer $apiKey")
        }
        val reply = httpCall("GET", "${id.baseUrl}/models", headers, null, readTimeoutMs = 15_000)
        if (reply.code !in 200..299) throw failureFor(reply, id.label)
        val ids = if (isGemini) {
            allStringFields(reply.body, "name").map { it.removePrefix("models/") }.filter { it.contains("gemini") }
        } else {
            allStringFields(reply.body, "id")
        }
        ids.distinct().sorted()
    }
}
