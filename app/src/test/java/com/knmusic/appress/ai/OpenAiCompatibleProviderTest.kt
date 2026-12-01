package com.knmusic.appress.ai

import com.knmusic.appress.core.AiNotConfiguredException
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OpenAiCompatibleProviderTest {
    private val server = MockWebServer()
    private val limits = mutableListOf<String?>()

    @Before
    fun startServer() {
        server.start()
    }

    @After
    fun stopServer() {
        server.shutdown()
    }

    private fun provider(key: String? = "sk-test") = OpenAiCompatibleProvider(
        id = ProviderId.GROQ,
        apiKey = { key },
        model = { "m-1" },
        baseUrl = server.url("/v1").toString(),
        onLimit = { limits += it },
    )

    @Test
    fun sendsBearerKeyAndModelThenReadsContentAndLimits() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("x-ratelimit-limit-requests", "30")
                .addHeader("x-ratelimit-remaining-requests", "12")
                .setBody("""{"choices":[{"message":{"role":"assistant","content":"{\"answer\": \"B\"}"}}]}""")
        )

        val text = provider().generate("hỏi")

        assertEquals("{\"answer\": \"B\"}", text)
        val request = server.takeRequest()
        assertEquals("Bearer sk-test", request.getHeader("Authorization"))
        assertEquals("/v1/chat/completions", request.path)
        assertTrue(request.body.readUtf8().contains("\"model\":\"m-1\""))
        assertEquals(listOf("Còn 12/30 yêu cầu"), limits)
    }

    @Test
    fun rateLimitCarriesRetryAfter() {
        server.enqueue(MockResponse().setResponseCode(429).addHeader("retry-after", "7"))

        val e = assertThrows(ProviderFailure::class.java) { runBlocking { provider().generate("x") } }

        assertEquals(FailureReason.RATE_LIMITED, e.reason)
        assertEquals(7_000L, e.retryAfterMs)
    }

    @Test
    fun invalidKeyIsReportedAsInvalidKey() {
        server.enqueue(MockResponse().setResponseCode(401))

        val e = assertThrows(ProviderFailure::class.java) { runBlocking { provider().generate("x") } }

        assertEquals(FailureReason.INVALID_KEY, e.reason)
    }

    @Test
    fun missingKeyIsNotConfigured() {
        assertThrows(AiNotConfiguredException::class.java) { runBlocking { provider(key = " ").generate("x") } }
    }
}
