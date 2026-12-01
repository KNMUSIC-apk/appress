package com.knmusic.appress.ai

import com.knmusic.appress.core.AiNotConfiguredException
import com.knmusic.appress.core.AiServiceException
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

class GeminiProviderTest {
    private lateinit var server: MockWebServer
    @Volatile private var status = 200
    @Volatile private var response = "{}"
    @Volatile private var seenKey: String? = null
    @Volatile private var seenPath: String? = null
    @Volatile private var seenBody = ""

    @Before
    fun startServer() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                seenKey = request.headers["x-goog-api-key"]
                seenPath = request.path
                seenBody = request.body.readUtf8()
                return MockResponse()
                    .setResponseCode(status)
                    .setHeader("Content-Type", "application/json")
                    .setBody(response)
            }
        }
        server.start()
    }

    @After
    fun stopServer() {
        server.shutdown()
    }

    private fun provider(key: String? = "test-key", model: String = "gemini-test") = GeminiProvider(
        apiKey = { key },
        model = { model },
        baseUrl = server.url("/v1beta").toString().trimEnd('/'),
    )

    private fun call(p: GeminiProvider = provider(), prompt: String = "x"): String =
        runBlocking { p.generate(prompt) }

    @Test
    fun sendsKeyModelAndPromptThenParsesEscapedText() {
        status = 200
        response = """{"candidates":[{"content":{"parts":[{"text":"Dòng 1\nĐáp \"đúng\""}]}}]}"""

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
        status = 200
        response = """{"candidates":[]}"""
        assertThrows(AiServiceException::class.java) { call() }
    }

    @Test
    fun unreachableServerIsIOException() {
        val p = GeminiProvider(apiKey = { "k" }, model = { "m" }, baseUrl = "http://127.0.0.1:1/v1beta")
        assertThrows(IOException::class.java) { call(p) }
    }
}
