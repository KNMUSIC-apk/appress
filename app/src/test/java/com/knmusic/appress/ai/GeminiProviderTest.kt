package com.knmusic.appress.ai

import com.knmusic.appress.core.AiNotConfiguredException
import com.knmusic.appress.core.AiServiceException
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

class GeminiProviderTest {
    private val server = MockWebServer()

    @Before
    fun startServer() {
        server.start()
    }

    @After
    fun stopServer() {
        server.shutdown()
    }

    private fun provider(key: String? = "test-key", model: String = "gemini-test", base: String? = null) = GeminiProvider(
        apiKey = { key },
        model = { model },
        baseUrl = base ?: server.url("/v1beta").toString(),
    )

    private fun call(p: GeminiProvider = provider(), prompt: String = "x"): String =
        runBlocking { p.generate(prompt) }

    private fun reply(code: Int, body: String = "{}") {
        server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    }

    @Test
    fun sendsKeyModelAndPromptThenParsesEscapedText() {
        reply(200, """{"candidates":[{"content":{"parts":[{"text":"Dòng 1\nĐáp \"đúng\""}]}]}]}""")

        val text = call(prompt = "Câu hỏi \"A\"\nB")

        assertEquals("Dòng 1\nĐáp \"đúng\"", text)
        val request = server.takeRequest()
        assertEquals("test-key", request.getHeader("x-goog-api-key"))
        assertEquals("/v1beta/models/gemini-test:generateContent", request.path)
        assertTrue(request.body.readUtf8().contains("\"text\":\"Câu hỏi \\\"A\\\"\\nB\""))
    }

    @Test
    fun httpErrorsBecomeServiceException() {
        for (code in listOf(400, 401, 403, 404, 429, 500)) {
            reply(code)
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
        reply(200, """{"candidates":[]}""")
        assertThrows(AiServiceException::class.java) { call() }
    }

    @Test
    fun unreachableServerIsIOException() {
        assertThrows(IOException::class.java) { call(provider(base = "http://127.0.0.1:1/v1beta")) }
    }
}
