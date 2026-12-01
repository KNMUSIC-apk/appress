package com.knmusic.appress.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeout
import java.io.IOException

/** Nguồn AI. Mỗi nhà cung cấp (Gemini, sau này khác) chỉ cần implement hàm này. */
interface AiProvider {
    val name: String

    /** Trả về văn bản thô từ model. Ném [AiNotConfiguredException] khi thiếu cấu hình, [IOException] khi mất mạng. */
    suspend fun generate(prompt: String): String
}

class AiNotConfiguredException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Lỗi phía dịch vụ AI (quota, model, máy chủ), không phải lỗi mạng. */
open class AiServiceException(message: String, cause: Throwable? = null) : Exception(message, cause)

enum class FailureKind { TIMEOUT, OFFLINE, NOT_CONFIGURED, UNKNOWN }

sealed interface SolveResult {
    data class Solved(val answer: Answer) : SolveResult
    data class Unclear(val message: String) : SolveResult
    data class Failed(val kind: FailureKind, val message: String) : SolveResult
    data object Busy : SolveResult
}

object PromptBuilder {
    private const val INSTRUCTIONS = """
Bạn là trợ lý giải câu hỏi. Chỉ dùng nội dung câu hỏi bên dưới.
Trả về DUY NHẤT một JSON hợp lệ, không markdown, theo mẫu:
{"answer": "B", "explanation": "Giải thích ngắn", "confidence": 0.98}
Quy tắc:
- Câu trắc nghiệm: answer là chữ cái đáp án (A, B, C hoặc D).
- Nếu câu hỏi thiếu dữ kiện, không rõ hoặc bị cắt xén: answer = "" và confidence = 0.
- Không bịa đáp án. explanation tối đa 2 câu, cùng ngôn ngữ với câu hỏi.

Câu hỏi:
"""

    fun build(question: DetectedQuestion): String = INSTRUCTIONS.trimIndent() + "\n" + question.toPrompt()
}

/**
 * Gọi AI có timeout, thử lại có kiểm soát và chỉ cho một yêu cầu chạy tại một thời điểm.
 */
class AiClient(
    private val provider: AiProvider,
    private val timeoutMs: Long = 20_000,
    private val maxAttempts: Int = 2,
    private val retryDelayMs: Long = 1_500,
) {
    private val gate = Mutex()

    suspend fun solve(question: DetectedQuestion): SolveResult {
        if (!gate.tryLock()) return SolveResult.Busy
        return try {
            attempt(question)
        } finally {
            gate.unlock()
        }
    }

    private suspend fun attempt(question: DetectedQuestion): SolveResult {
        var lastFailure: SolveResult.Failed? = null
        for (i in 0 until maxAttempts) {
            try {
                val raw = withTimeout(timeoutMs) { provider.generate(PromptBuilder.build(question)) }
                return when (val parsed = AnswerParser.parse(raw, question.labels)) {
                    is ParseResult.Valid -> SolveResult.Solved(parsed.answer)
                    is ParseResult.Rejected -> SolveResult.Unclear(parsed.reason)
                }
            } catch (e: TimeoutCancellationException) {
                lastFailure = SolveResult.Failed(FailureKind.TIMEOUT, "Hết thời gian chờ AI")
            } catch (e: CancellationException) {
                throw e
            } catch (e: AiNotConfiguredException) {
                return SolveResult.Failed(FailureKind.NOT_CONFIGURED, "AI chưa được cấu hình")
            } catch (e: IOException) {
                lastFailure = SolveResult.Failed(FailureKind.OFFLINE, "Không có kết nối mạng")
            } catch (e: Exception) {
                return SolveResult.Failed(FailureKind.UNKNOWN, "Lỗi AI: ${e.message ?: e::class.java.simpleName}")
            }
            if (i < maxAttempts - 1) delay(retryDelayMs)
        }
        return lastFailure ?: SolveResult.Failed(FailureKind.UNKNOWN, "Lỗi AI")
    }
}
