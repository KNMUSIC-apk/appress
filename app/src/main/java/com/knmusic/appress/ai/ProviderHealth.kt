package com.knmusic.appress.ai

import com.knmusic.appress.ai.FailureReason.BAD_REQUEST
import com.knmusic.appress.ai.FailureReason.INVALID_KEY
import com.knmusic.appress.ai.FailureReason.NO_TEXT
import com.knmusic.appress.ai.FailureReason.OTHER
import com.knmusic.appress.ai.FailureReason.RATE_LIMITED
import com.knmusic.appress.ai.FailureReason.UNAVAILABLE
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class HealthStatus { UNTESTED, OK, RATE_LIMITED, UNAVAILABLE, INVALID_KEY, ERROR }

/** Trạng thái lúc chạy của một nhà cung cấp. [blockedUntilMs] là lúc được thử lại. */
data class Health(
    val status: HealthStatus = HealthStatus.UNTESTED,
    val message: String = "",
    val blockedUntilMs: Long = 0L,
    val limit: String? = null,
)

/** Theo dõi lỗi và giới hạn của từng nhà cung cấp để chuyển sang nhà cung cấp khác. */
class ProviderHealth {
    private val states = MutableStateFlow<Map<ProviderId, Health>>(emptyMap())
    val flow: StateFlow<Map<ProviderId, Health>> = states.asStateFlow()

    fun of(id: ProviderId): Health = states.value[id] ?: Health()

    fun isBlocked(id: ProviderId, nowMs: Long): Boolean = nowMs < of(id).blockedUntilMs

    fun markOk(id: ProviderId) = edit(id) { Health(HealthStatus.OK, "Hoạt động bình thường", 0L, it.limit) }

    fun setLimit(id: ProviderId, limit: String?) = edit(id) { it.copy(limit = limit) }

    fun markFailure(id: ProviderId, failure: ProviderFailure, nowMs: Long) {
        val (status, waitMs) = when (failure.reason) {
            RATE_LIMITED -> HealthStatus.RATE_LIMITED to (failure.retryAfterMs ?: 60_000L)
            UNAVAILABLE -> HealthStatus.UNAVAILABLE to 30_000L
            INVALID_KEY -> HealthStatus.INVALID_KEY to FOREVER
            BAD_REQUEST -> HealthStatus.ERROR to 60_000L
            NO_TEXT -> HealthStatus.ERROR to 0L
            OTHER -> HealthStatus.ERROR to 30_000L
        }
        val until = if (waitMs == FOREVER) FOREVER else nowMs + waitMs
        edit(id) { Health(status, failure.message ?: "Lỗi", until, it.limit) }
    }

    fun markUnreachable(id: ProviderId, nowMs: Long) =
        edit(id) { Health(HealthStatus.UNAVAILABLE, "Không kết nối được", nowMs + 30_000L, it.limit) }

    fun markError(id: ProviderId, message: String, nowMs: Long) =
        edit(id) { Health(HealthStatus.ERROR, message, nowMs + 30_000L, it.limit) }

    /** Gọi khi key hoặc model đổi: xóa mọi trạng thái cũ, kể cả "key sai" đang chặn. */
    fun reset(id: ProviderId) = edit(id) { Health() }

    private fun edit(id: ProviderId, transform: (Health) -> Health) {
        states.update { map -> map + (id to transform(map[id] ?: Health())) }
    }

    private companion object {
        const val FOREVER = Long.MAX_VALUE
    }
}
