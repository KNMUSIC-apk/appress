package com.knmusic.appress.ai

import com.knmusic.appress.core.AiServiceException

enum class FailureReason { RATE_LIMITED, UNAVAILABLE, INVALID_KEY, BAD_REQUEST, NO_TEXT, OTHER }

/** Lỗi của một nhà cung cấp, kèm lý do để chuyển sang nhà cung cấp khác đúng lúc. */
class ProviderFailure(
    val reason: FailureReason,
    message: String,
    val retryAfterMs: Long? = null,
) : AiServiceException(message)

/** Ánh xạ mã HTTP sang lỗi có lý do rõ ràng. Thông báo không chứa key. */
internal fun failureFor(reply: HttpReply, label: String): ProviderFailure {
    val code = reply.code
    return when {
        code == 429 -> ProviderFailure(
            FailureReason.RATE_LIMITED,
            "$label hết quota hoặc gửi quá nhanh (429)",
            retryAfterMs(reply.headers),
        )
        code == 401 || code == 403 -> ProviderFailure(
            FailureReason.INVALID_KEY,
            "API key $label sai hoặc chưa được phép dùng ($code)",
        )
        code == 400 -> ProviderFailure(
            FailureReason.BAD_REQUEST,
            "$label từ chối yêu cầu (400): key hoặc tên model không hợp lệ",
        )
        code == 404 -> ProviderFailure(FailureReason.BAD_REQUEST, "$label không tìm thấy model (404)")
        code >= 500 -> ProviderFailure(FailureReason.UNAVAILABLE, "$label tạm thời lỗi máy chủ ($code)")
        else -> ProviderFailure(FailureReason.OTHER, "$label lỗi HTTP $code")
    }
}

private fun retryAfterMs(headers: Map<String, String>): Long? =
    headers["retry-after"]?.trim()?.toLongOrNull()?.times(1_000L)

/** Giới hạn còn lại nếu nhà cung cấp trả header x-ratelimit-* (ví dụ OpenAI, Groq). Không có thì null. */
internal fun limitFrom(headers: Map<String, String>): String? {
    val remaining = headers["x-ratelimit-remaining-requests"]?.toIntOrNull() ?: return null
    val limit = headers["x-ratelimit-limit-requests"]?.toIntOrNull()
    return if (limit != null) "Còn $remaining/$limit yêu cầu" else "Còn $remaining yêu cầu"
}
