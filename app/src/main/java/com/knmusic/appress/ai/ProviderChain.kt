package com.knmusic.appress.ai

import com.knmusic.appress.core.AiNotConfiguredException
import com.knmusic.appress.core.AiProvider
import com.knmusic.appress.core.AiServiceException
import kotlinx.coroutines.CancellationException
import java.io.IOException

/** Một nhà cung cấp đang bật, có key, kèm id để ghi trạng thái. */
class ProviderEntry(val id: ProviderId, val provider: AiProvider)

/** Lượt thử thứ [attempt] bắt đầu từ nhà cung cấp kế tiếp, rồi quay vòng. Thứ tự ưu tiên vẫn giữ nguyên. */
fun List<ProviderEntry>.rotatedFrom(attempt: Int): List<ProviderEntry> {
    if (isEmpty()) return this
    val k = attempt % size
    return drop(k) + take(k)
}

/**
 * Thử lần lượt các nhà cung cấp theo thứ tự ưu tiên. Lỗi, hết quota hoặc không kết nối được
 * thì ghi trạng thái, nghỉ một khoảng và chuyển sang nhà cung cấp kế tiếp.
 */
class ProviderChain(
    private val entries: () -> List<ProviderEntry>,
    private val health: ProviderHealth,
    private val clock: () -> Long = System::currentTimeMillis,
) : AiProvider {
    override val name = "Chuỗi nhà cung cấp AI"

    override suspend fun generate(prompt: String): String {
        val list = entries()
        if (list.isEmpty()) throw AiNotConfiguredException("Chưa bật nhà cung cấp AI nào có API key")

        val errors = mutableListOf<Throwable>()
        val notes = mutableListOf<String>()
        for (entry in list) {
            if (health.isBlocked(entry.id, clock())) {
                notes += "${entry.id.label} đang tạm nghỉ"
                errors += AiServiceException("tạm nghỉ")
                continue
            }
            try {
                val text = entry.provider.generate(prompt)
                health.markOk(entry.id)
                return text
            } catch (e: CancellationException) {
                throw e
            } catch (e: AiNotConfiguredException) {
                notes += "${entry.id.label} chưa có key"
                errors += e
            } catch (e: ProviderFailure) {
                health.markFailure(entry.id, e, clock())
                notes += e.message.orEmpty()
                errors += e
            } catch (e: IOException) {
                health.markUnreachable(entry.id, clock())
                notes += "${entry.id.label} không kết nối được"
                errors += e
            } catch (e: Exception) {
                val msg = e.message ?: "lỗi không xác định"
                health.markError(entry.id, msg, clock())
                notes += "${entry.id.label}: $msg"
                errors += e
            }
        }
        if (errors.all { it is IOException }) throw IOException("Không kết nối được nhà cung cấp AI nào")
        throw AiServiceException("Tất cả nhà cung cấp AI đều lỗi: " + notes.joinToString("; "))
    }
}
