package com.knmusic.appress.ai

import com.knmusic.appress.core.AiNotConfiguredException
import com.knmusic.appress.core.AiServiceException
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.net.InetSocketAddress

class GeminiProviderTest {
    private lateinit var server: HttpServer
    @Volatile private var status = 200
    @Volatile private var response = "{}"
    @Volatile private var seenKey: String? = null
    @Volatile private var seenPath: String? = null
    @Volatile private var seenBody = ""

    @Before
    fun startServer() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            seenKey = ex.requestHeaders.getFirst("x-goog-api-key")
            seenPath = ex.requestURI.path
            seenBody = ex.requestBody.readBytes().toString(Charsets.UTF_8)
            val bytes = response.toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(status, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
    }

    @After
    fun stopServer() {
        server.stop(0)
    }

    private fun provider(key: String? = "test-key", model: String = "gemini-test") = GeminiProvider(
        apiKey = { key },
        model = { model },
        baseUrl = "http://127.0.0.1:${server.address.port}/v1beta",
    )

    private fun call(p: GeminiProvider = provider(), prompt: String = "x"): String =
        runBlocking { p.generate(prompt) }

    @Test
    fun sendsKeyModelAndPromptThenParsesEscapedText() {
        response = """{"candidates":[{"content":{"parts":[{"text":"Dòng 1\nĐáp \"đúng\""}]}]}]}"""

        val text = call(prompt = "Câu hỏi \"A\"\nB")

        assertEquals("Dòng 1\nĐáp \"đúng\"", text)
        assertEquals("test-key", seenKey)
        assertEquals("/v1beta/models/gemini-test:generateContent", seenPath)
        assertTrue(seenBody.contains("\"text\":\"Câu hỏi \\\"A\\\"\\nB\""))
    }

    @Test
    fun httpErrorsBecomeServiceException() {
        for (code in listOf(400, 401, 403, 404, 429, 500)) {
            status = code
            response = "{}"
            val e = assertThrows(AiServiceException::class.java) { call() }
            assertTrue("mã $code", e.message!!.isNotBlank())
        }
    }

    @Test
    fun missingKeyIsNotConfigured() {
        assertThrows(AiNotConfiguredException::class.java) { call(provider(key = "  ")) }
        assertThrows(AiNotConfiguredException::class.java) { call(provider(key = null)) }
    }

    @Test
    fun responseWithoutTextIsServiceException() {
        response = """{"candidates":[]}"""
        assertThrows(AiServiceException::class.java) { call() }
    }

    @Test
    fun unreachableServerIsIOException() {
        val p = GeminiProvider(apiKey = { "k" }, model = { "m" }, baseUrl = "http://127.0.0.1:1/v1beta")
        assertThrows(IOException::class.java) { call(p) }
    }
}
