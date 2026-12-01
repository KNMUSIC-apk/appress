package com.knmusic.appress.ai

import com.knmusic.appress.core.AiNotConfiguredException
import com.knmusic.appress.core.AiProvider
import com.knmusic.appress.core.AiServiceException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ProviderChainTest {
    private class Fake(private val result: suspend () -> String) : AiProvider {
        override val name = "fake"
        var calls = 0
        override suspend fun generate(prompt: String): String {
            calls++
            return result()
        }
    }

    private var now = 1_000L
    private val health = ProviderHealth()

    private fun chain(vararg entries: Pair<ProviderId, AiProvider>) = ProviderChain(
        entries = { entries.map { ProviderEntry(it.first, it.second) } },
        health = health,
        clock = { now },
    )

    private fun ok(text: String) = Fake { text }
    private fun fail(e: Throwable) = Fake { throw e }

    @Test
    fun usesFirstProviderWhenItWorks() = runBlocking {
        val first = ok("A")
        val second = ok("B")

        assertEquals("A", chain(ProviderId.GROQ to first, ProviderId.OPENAI to second).generate("x"))

        assertEquals(0, second.calls)
        assertEquals(HealthStatus.OK, health.of(ProviderId.GROQ).status)
    }

    @Test
    fun switchesToNextWhenRateLimitedAndSkipsItDuringWait() = runBlocking {
        val groq = fail(ProviderFailure(FailureReason.RATE_LIMITED, "Groq hết quota", retryAfterMs = 60_000L))
        val openai = ok("B")
        val c = chain(ProviderId.GROQ to groq, ProviderId.OPENAI to openai)

        assertEquals("B", c.generate("x"))
        assertEquals(HealthStatus.RATE_LIMITED, health.of(ProviderId.GROQ).status)

        assertEquals("B", c.generate("x"))
        assertEquals(1, groq.calls)
    }

    @Test
    fun retriesProviderAfterWaitElapses() = runBlocking {
        var attempts = 0
        val groq = Fake {
            attempts++
            if (attempts == 1) throw ProviderFailure(FailureReason.UNAVAILABLE, "Groq lỗi 503")
            "A"
        }
        val c = chain(ProviderId.GROQ to groq, ProviderId.OPENAI to ok("B"))

        assertEquals("B", c.generate("x"))
        now += 60_000L
        assertEquals("A", c.generate("x"))
    }

    @Test
    fun invalidKeyStaysBlockedUntilReset() = runBlocking {
        val groq = fail(ProviderFailure(FailureReason.INVALID_KEY, "Key Groq sai"))
        val c = chain(ProviderId.GROQ to groq, ProviderId.OPENAI to ok("B"))

        assertEquals("B", c.generate("x"))
        now += 10_000_000L
        assertEquals("B", c.generate("x"))
        assertEquals(1, groq.calls)

        health.reset(ProviderId.GROQ)
        assertEquals("B", c.generate("x"))
        assertEquals(2, groq.calls)
    }

    @Test
    fun networkFailureOnEveryProviderIsIOException() {
        val c = chain(ProviderId.GROQ to fail(IOException("x")), ProviderId.OPENAI to fail(IOException("y")))
        assertThrows(IOException::class.java) { runBlocking { c.generate("x") } }
    }

    @Test
    fun mixedFailuresListEveryProviderInServiceException() {
        val c = chain(
            ProviderId.GROQ to fail(ProviderFailure(FailureReason.RATE_LIMITED, "Groq hết quota")),
            ProviderId.OPENAI to fail(IOException("mất mạng")),
        )
        val e = assertThrows(AiServiceException::class.java) { runBlocking { c.generate("x") } }
        assertTrue(e.message!!.contains("Groq hết quota"))
        assertTrue(e.message!!.contains("OpenAI không kết nối được"))
    }

    @Test
    fun noEnabledProviderIsNotConfigured() {
        assertThrows(AiNotConfiguredException::class.java) { runBlocking { chain().generate("x") } }
    }

    @Test
    fun cancellationIsNotSwallowed() {
        val c = chain(ProviderId.GROQ to fail(CancellationException("hủy")), ProviderId.OPENAI to ok("B"))
        assertThrows(CancellationException::class.java) { runBlocking { c.generate("x") } }
    }
}
