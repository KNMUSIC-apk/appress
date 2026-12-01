package com.knmusic.appress.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class AiClientTest {
    private val question = DetectedQuestion(
        stem = "Câu 3: Hãy tính 2 + 5 x 3",
        options = listOf(Option('A', "17"), Option('B', "21")),
    )

    private class ScriptedProvider(private val script: suspend (Int) -> String) : AiProvider {
        override val name = "test"
        var calls = 0
            private set

        override suspend fun generate(prompt: String): String {
            calls++
            return script(calls)
        }
    }

    private fun client(provider: AiProvider, timeoutMs: Long = 1_000, attempts: Int = 2) =
        AiClient(provider, timeoutMs = timeoutMs, maxAttempts = attempts, retryDelayMs = 1)

    @Test
    fun successReturnsSolvedAnswer() = runBlocking {
        val p = ScriptedProvider { """{"answer": "A", "explanation": "x", "confidence": 0.95}""" }
        val r = client(p).solve(question)
        assertEquals("A", (r as SolveResult.Solved).answer.answer)
        assertEquals(1, p.calls)
    }

    @Test
    fun promptContainsQuestionAndOptions() {
        val prompt = PromptBuilder.build(question)
        assertTrue(prompt.contains("Câu 3: Hãy tính 2 + 5 x 3"))
        assertTrue(prompt.contains("B. 21"))
        assertTrue(prompt.contains("DUY NHẤT một JSON"))
    }

    @Test
    fun timeoutIsReportedAfterRetries() = runBlocking {
        val p = ScriptedProvider { delay(5_000); "" }
        val r = client(p, timeoutMs = 30, attempts = 2).solve(question)
        assertEquals(FailureKind.TIMEOUT, (r as SolveResult.Failed).kind)
        assertEquals(2, p.calls)
    }

    @Test
    fun offlineIsReportedAsNetworkFailure() = runBlocking {
        val p = ScriptedProvider { throw IOException("unreachable") }
        val r = client(p).solve(question)
        assertEquals(FailureKind.OFFLINE, (r as SolveResult.Failed).kind)
    }

    @Test
    fun retrySucceedsAfterTransientNetworkError() = runBlocking {
        val p = ScriptedProvider { n -> if (n == 1) throw IOException("flaky") else """{"answer": "B", "confidence": 0.9}""" }
        val r = client(p).solve(question)
        assertEquals("B", (r as SolveResult.Solved).answer.answer)
        assertEquals(2, p.calls)
    }

    @Test
    fun missingConfigurationIsNotRetried() = runBlocking {
        val p = ScriptedProvider { throw AiNotConfiguredException("no google-services.json") }
        val r = client(p).solve(question)
        assertEquals(FailureKind.NOT_CONFIGURED, (r as SolveResult.Failed).kind)
        assertEquals(1, p.calls)
    }

    @Test
    fun serviceErrorIsUnknownAndNotRetried() = runBlocking {
        val p = ScriptedProvider { throw AiServiceException("quota exceeded") }
        val r = client(p).solve(question)
        assertEquals(FailureKind.UNKNOWN, (r as SolveResult.Failed).kind)
        assertEquals(1, p.calls)
    }

    @Test
    fun emptyAnswerIsUnclearNotInvented() = runBlocking {
        val p = ScriptedProvider { """{"answer": "", "confidence": 0}""" }
        val r = client(p).solve(question)
        assertTrue(r is SolveResult.Unclear)
    }

    @Test
    fun secondRequestWhileBusyIsRejected() = runBlocking {
        val release = CompletableDeferred<Unit>()
        val p = ScriptedProvider { release.await(); """{"answer": "A", "confidence": 0.9}""" }
        val c = client(p)
        val first = async { c.solve(question) }
        delay(20)
        assertTrue(c.solve(question) is SolveResult.Busy)
        release.complete(Unit)
        assertTrue(first.await() is SolveResult.Solved)
    }
}
