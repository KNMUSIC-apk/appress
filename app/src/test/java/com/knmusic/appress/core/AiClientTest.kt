package com.knmusic.appress.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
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
        val prompts = mutableListOf<String>()

        override suspend fun generate(prompt: String): String {
            calls++
            prompts += prompt
            return script(calls)
        }
    }

    /** [retries] là số lần thử lại sau lần đầu, khớp mặc định của app (2). */
    private fun client(provider: AiProvider, timeoutMs: Long = 1_000, retries: Int = 2) =
        AiClient({ provider }, timeoutMs = timeoutMs, retries = retries, retryDelayMs = 1)

    private val answerB = """{"answer": "B", "explanation": "x", "confidence": 0.9}"""

    @Test
    fun successReturnsSolvedAnswerWithoutRetry() = runBlocking {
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
    fun promptNotesMissingOptionsFromPartialCapture() {
        val cut = DetectedQuestion("Câu 1: ?", listOf(Option('B', "21"), Option('D', "9")))
        assertEquals(listOf('A', 'C'), cut.missingLabels)
        assertTrue(PromptBuilder.build(cut).contains("thiếu lựa chọn A, C"))
        assertFalse(PromptBuilder.build(question).contains("thiếu lựa chọn"))
    }

    @Test
    fun retryPromptAddsNoteOnlyForRetries() {
        assertTrue(PromptBuilder.build(question, retry = true).contains("Lần trước bạn chưa trả lời được"))
        assertFalse(PromptBuilder.build(question).contains("Lần trước bạn chưa trả lời được"))
    }

    @Test
    fun timeoutIsRetriedTwiceThenReported() = runBlocking {
        val p = ScriptedProvider { delay(5_000); "" }
        val r = client(p, timeoutMs = 30).solve(question)
        assertEquals(FailureKind.TIMEOUT, (r as SolveResult.Failed).kind)
        assertEquals(3, p.calls)
    }

    @Test
    fun offlineIsRetriedTwiceThenReportedAsNetworkFailure() = runBlocking {
        val p = ScriptedProvider { throw IOException("unreachable") }
        val r = client(p).solve(question)
        assertEquals(FailureKind.OFFLINE, (r as SolveResult.Failed).kind)
        assertEquals(3, p.calls)
    }

    @Test
    fun retrySucceedsAfterTransientNetworkError() = runBlocking {
        val p = ScriptedProvider { n -> if (n == 1) throw IOException("flaky") else answerB }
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
    fun emptyAnswerIsUnclearNeedingScanAfterRetries() = runBlocking {
        val p = ScriptedProvider { """{"answer": "", "confidence": 0}""" }
        val r = client(p).solve(question)
        val unclear = r as SolveResult.Unclear
        assertTrue(unclear.needsScan)
        assertEquals(3, p.calls)
    }

    @Test
    fun malformedReplyIsRetriedButDoesNotAskForScan() = runBlocking {
        val p = ScriptedProvider { "không phải JSON" }
        val r = client(p).solve(question)
        assertFalse((r as SolveResult.Unclear).needsScan)
        assertEquals(3, p.calls)
    }

    @Test
    fun unclearThenSuccessUsesRetryPromptAndStops() = runBlocking {
        val p = ScriptedProvider { n -> if (n == 1) """{"answer": "", "explanation": "thiếu"}""" else answerB }
        val r = client(p).solve(question)
        assertEquals("B", (r as SolveResult.Solved).answer.answer)
        assertEquals(2, p.calls)
        assertFalse(p.prompts[0].contains("Lần trước"))
        assertTrue(p.prompts[1].contains("Lần trước bạn chưa trả lời được"))
    }

    @Test
    fun lowConfidenceAnswerIsReturnedWithoutRetry() = runBlocking {
        val p = ScriptedProvider { """{"answer": "A", "explanation": "đoán", "confidence": 0.3}""" }
        val r = client(p).solve(question) as SolveResult.Solved
        assertEquals("A", r.answer.answer)
        assertTrue(r.answer.lowConfidence)
        assertEquals(1, p.calls)
    }

    @Test
    fun onRetryIsCalledBeforeEachRetry() = runBlocking {
        val p = ScriptedProvider { n -> if (n < 3) "" else answerB }
        var retries = 0
        client(p).solve(question) { retries++ }
        assertEquals(2, retries)
    }

    @Test
    fun zeroRetriesMeansSingleAttempt() = runBlocking {
        val p = ScriptedProvider { "" }
        client(p, retries = 0).solve(question)
        assertEquals(1, p.calls)
    }

    @Test
    fun retryUsesNextEnabledProvider() = runBlocking {
        val slow = ScriptedProvider { delay(5_000); "" }
        val fast = ScriptedProvider { answerB }
        val c = AiClient({ attempt -> if (attempt == 0) slow else fast }, timeoutMs = 30, retryDelayMs = 1)
        val r = c.solve(question)
        assertEquals("B", (r as SolveResult.Solved).answer.answer)
        assertEquals(1, slow.calls)
        assertEquals(1, fast.calls)
    }

    @Test
    fun clientRecoversForNextQuestionAfterFailure() = runBlocking {
        val p = ScriptedProvider { n -> if (n == 1) throw AiServiceException("quota") else answerB }
        val c = client(p)
        assertTrue(c.solve(question) is SolveResult.Failed)
        assertEquals("B", (c.solve(question) as SolveResult.Solved).answer.answer)
    }

    @Test
    fun totalBudgetStopsRetriesWhenTimeIsUp() = runBlocking {
        var now = 0L
        // Mỗi lần gọi tốn 60 ms (đồng hồ giả). Ngân sách 100 ms: chỉ kịp 2 lần thử.
        val p = ScriptedProvider { now += 60; throw IOException("down") }
        val c = AiClient({ p }, timeoutMs = 1_000, retries = 2, retryDelayMs = 1, budgetMs = 100, nowMs = { now })
        val r = c.solve(question)
        assertEquals(FailureKind.OFFLINE, (r as SolveResult.Failed).kind)
        assertEquals(2, p.calls)
    }

    @Test
    fun cancelledRequestThrowsInsteadOfReportingFailure() = runBlocking {
        val p = ScriptedProvider { delay(10_000); "" }
        val job = async { client(p, timeoutMs = 20_000).solve(question) }
        delay(20)
        job.cancel()
        try {
            job.await()
            fail("Hủy phải ném CancellationException")
        } catch (e: CancellationException) {
            // Đúng: câu hỏi bị thay thế, không phải lỗi AI.
        }
    }
}
