package com.knmusic.appress.ai

import java.net.HttpURLConnection
import java.net.URL

/** Kết quả HTTP. Tên header được chuyển về chữ thường. */
internal class HttpReply(val code: Int, val body: String, val headers: Map<String, String>)

/** Gọi HTTP đồng bộ; phải chạy trên Dispatchers.IO. Ném IOException khi mất mạng hoặc hết thời gian chờ. */
internal fun httpCall(
    method: String,
    url: String,
    headers: Map<String, String>,
    body: String?,
    readTimeoutMs: Int,
): HttpReply {
    val conn = URL(url).openConnection() as HttpURLConnection
    try {
        conn.requestMethod = method
        // shortcut: timeout cố định cho mọi nhà cung cấp, đủ ngắn để chuyển sang nhà cung cấp kế tiếp kịp thời; nâng nếu model chậm bị cắt sớm
        conn.connectTimeout = 4_000
        conn.readTimeout = readTimeoutMs
        headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
        if (body != null) {
            conn.doOutput = true
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val replyHeaders = HashMap<String, String>()
        for ((k, v) in conn.headerFields) {
            if (k != null) replyHeaders[k.lowercase()] = v.firstOrNull().orEmpty()
        }
        return HttpReply(code, text, replyHeaders)
    } finally {
        conn.disconnect()
    }
}
