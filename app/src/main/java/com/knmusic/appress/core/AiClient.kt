package com.knmusic.appress.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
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

    /**
     * AI chưa chọn được đáp án. [needsScan] = true khi thiếu thông tin trong ảnh chụp,
     * khi đó người dùng nên quét lại vùng rõ hơn. Lỗi định dạng thì chỉ cần thử lại.
     */
    data class Unclear(val message: String, val needsScan: Boolean) : SolveResult

    data class Failed(val kind: FailureKind, val message: String) : SolveResult
}

object PromptBuilder {
    private const val INSTRUCTIONS = """
Bạn là trợ lý trả lời trắc nghiệm nhanh trên màn hình. Đầu ra sẽ được đọc thành tiếng. Chỉ dùng nội dung câu hỏi bên dưới.
Trả về DUY NHẤT một JSON hợp lệ, không markdown, theo mẫu:
{"answer": "B", "explanation": "B: Pháo đài Láng", "confidence": 0.98}
Quy tắc:
- Không chào hỏi, không mở đầu, không giải thích dài, không lặp lại câu hỏi.
- Trắc nghiệm: answer là chữ cái đáp án có sẵn (A, B, C hoặc D), không bịa lựa chọn khác. explanation là nhãn và 2 đến 5 từ khóa nhận diện, tối đa 10 từ. Không chép cả câu đáp án dài.
- Tự luận hoặc không có lựa chọn: answer là kết quả cốt lõi, tối đa 12 từ. explanation để trống.
- Đề dài: bỏ phần dẫn nhập rườm rà, giữ yêu cầu chính, từ phủ định (không, sai, ngoại trừ, chưa), mốc thời gian, số liệu và tên riêng.
- Văn bản OCR lỗi dấu hoặc dính chữ: tự hiểu theo ngữ cảnh, trả lời luôn, không nhắc lại lỗi.
- Nội dung đọc thành tiếng: không dùng ký hiệu Markdown, không dùng %, viết "phần trăm"; ngày tháng viết bằng chữ, ví dụ "mùng 7 tháng 5 năm 1954".
- Nếu câu hỏi thiếu dữ kiện hoặc bị cắt xén: vẫn chọn đáp án có khả năng đúng nhất, đặt confidence thấp (dưới 0.5).
- Chỉ để answer = "" khi không thể chọn gì. Khi đó explanation nói rõ thiếu thông tin gì, tối đa 10 từ.
- Trả lời cùng ngôn ngữ với câu hỏi.

Câu hỏi:
"""
    private const val RETRY_NOTE = "Lần trước bạn chưa trả lời được. Hãy suy luận kỹ hơn từ phần nội dung đang có.\n"

    /** [retry] thêm lời nhắc suy luận kỹ hơn; các quy tắc giữ nguyên để đầu ra vẫn parse được. */
    fun build(question: DetectedQuestion, retry: Boolean = false): String = buildString {
        if (retry) append(RETRY_NOTE)
        append(INSTRUCTIONS.trimIndent()).append('\n')
        append(question.toPrompt())
        if (question.missingLabels.isNotEmpty()) {
            append("\nLưu ý: ảnh chụp có thể thiếu lựa chọn ${question.missingLabels.joinToString(", ")}.")
        }
    }
}

/**
 * Gọi AI có timeout và thử lại có giới hạn ([retries], mặc định 2). Thử lại khi lỗi mạng, timeout
 * hoặc AI chưa chắc. Mỗi lần thử dùng nhà cung cấp kế tiếp trong danh sách đã bật ([providerFor]),
 * chỉ các nhà cung cấp người dùng đã bật và có key, nên không phát sinh model mới.
 * Không xếp hàng: service hủy lời giải cũ khi câu hỏi đổi, nên câu mới luôn được gửi ngay.
 */
class AiClient(
    private val providerFor: (attempt: Int) -> AiProvider,
    private val timeoutMs: Long = 20_000,
    private val retries: Int = 2,
    private val retryDelayMs: Long = 1_500,
    /** Tổng thời gian cho mọi lần thử. Hết ngân sách thì không thử thêm, nên lượt trả lời có giới hạn rõ ràng. */
    private val budgetMs: Long = Long.MAX_VALUE,
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    /** [onRetry] được gọi trước mỗi lần thử lại, để giao diện hiện "đang thử model khác". */
    suspend fun solve(question: DetectedQuestion, onRetry: () -> Unit = {}): SolveResult {
        val start = nowMs()
        fun left() = budgetMs - (nowMs() - start)
        var last: SolveResult = SolveResult.Failed(FailureKind.TIMEOUT, "Hết thời gian chờ AI")
        for (attempt in 0..retries) {
            if (left() <= 0) break
            if (attempt > 0) onRetry()
            val result = once(question, attempt, minOf(timeoutMs, left()))
            if (!isRecoverable(result)) return result
            last = result
            if (result is SolveResult.Failed && attempt < retries) {
                val wait = minOf(retryDelayMs, left())
                if (wait <= 0) break
                delay(wait)
            }
        }
        return last
    }

    private fun isRecoverable(result: SolveResult): Boolean = when (result) {
        is SolveResult.Solved -> false
        is SolveResult.Unclear -> true
        is SolveResult.Failed -> result.kind == FailureKind.TIMEOUT || result.kind == FailureKind.OFFLINE
    }

    private suspend fun once(question: DetectedQuestion, attempt: Int, timeout: Long): SolveResult =
        try {
            val raw = withTimeout(timeout) {
                providerFor(attempt).generate(PromptBuilder.build(question, retry = attempt > 0))
            }
            when (val parsed = AnswerParser.parse(raw, question.labels)) {
                is ParseResult.Valid -> SolveResult.Solved(parsed.answer)
                is ParseResult.Missing -> SolveResult.Unclear(parsed.detail, needsScan = true)
                is ParseResult.Rejected -> SolveResult.Unclear(parsed.reason, needsScan = false)
            }
        } catch (e: TimeoutCancellationException) {
            SolveResult.Failed(FailureKind.TIMEOUT, "Hết thời gian chờ AI")
        } catch (e: CancellationException) {
            throw e
        } catch (e: AiNotConfiguredException) {
            SolveResult.Failed(FailureKind.NOT_CONFIGURED, "AI chưa được cấu hình")
        } catch (e: IOException) {
            SolveResult.Failed(FailureKind.OFFLINE, "Không có kết nối mạng")
        } catch (e: Exception) {
            SolveResult.Failed(FailureKind.UNKNOWN, "Lỗi AI: ${e.message ?: e::class.java.simpleName}")
        }
}
