package com.knmusic.appress.ai

import com.knmusic.appress.core.AiProvider
import com.knmusic.appress.settings.ProviderSettingsStore
import kotlinx.coroutines.CancellationException
import java.io.IOException

/** Dựng nhà cung cấp từ cài đặt, và các thao tác của màn Cài đặt (lưu key, kiểm tra kết nối). */
class ProviderManager(
    val store: ProviderSettingsStore,
    private val health: ProviderHealth,
) {
    fun provider(
        id: ProviderId,
        apiKey: () -> String? = { store.apiKey(id) },
        model: () -> String = { store.model(id) },
    ): AiProvider {
        val onLimit: (String?) -> Unit = { health.setLimit(id, it) }
        return if (id == ProviderId.GEMINI) {
            GeminiProvider(apiKey = apiKey, model = model, onLimit = onLimit)
        } else {
            OpenAiCompatibleProvider(id = id, apiKey = apiKey, model = model, onLimit = onLimit)
        }
    }

    /** Nhà cung cấp đang bật và có key, theo thứ tự ưu tiên. */
    fun activeEntries(): List<ProviderEntry> = store.order()
        .filter { store.enabled(it) && store.apiKey(it) != null }
        .map { ProviderEntry(it, provider(it)) }

    fun hasUsable(): Boolean = activeEntries().isNotEmpty()

    fun saveKey(id: ProviderId, key: String) {
        store.saveKey(id, key)
        health.reset(id)
    }

    fun clearKey(id: ProviderId) {
        store.clearKey(id)
        health.reset(id)
    }

    /**
     * Kiểm tra bằng key đang nhập (nếu có) hoặc key đã lưu, rồi cập nhật trạng thái.
     * Trả về thông báo tiếng Việt cho người dùng; không bao giờ chứa key.
     */
    suspend fun test(id: ProviderId, typedKey: String?, typedModel: String?): String {
        val key = typedKey?.trim()?.takeIf { it.isNotEmpty() } ?: store.apiKey(id)
            ?: return "Chưa có API key ${id.label}"
        val model = typedModel?.trim()?.takeIf { it.isNotEmpty() } ?: store.model(id)
        val probe = provider(id, apiKey = { key }, model = { model })
        return try {
            probe.generate(TEST_PROMPT)
            health.markOk(id)
            "Kết nối thành công (model $model)"
        } catch (e: CancellationException) {
            throw e
        } catch (e: ProviderFailure) {
            health.markFailure(id, e, System.currentTimeMillis())
            e.message ?: "Lỗi từ ${id.label}"
        } catch (e: IOException) {
            health.markUnreachable(id, System.currentTimeMillis())
            "Không kết nối được ${id.label}. Kiểm tra mạng."
        } catch (e: Exception) {
            val msg = e.message ?: "Lỗi không xác định"
            health.markError(id, msg, System.currentTimeMillis())
            msg
        }
    }

    private companion object {
        const val TEST_PROMPT = "Trả về JSON {\"ok\": true}"
    }
}
