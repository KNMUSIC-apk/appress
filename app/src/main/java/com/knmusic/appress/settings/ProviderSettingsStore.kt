package com.knmusic.appress.settings

import android.content.Context
import com.knmusic.appress.ai.ProviderId

/**
 * Cài đặt các nhà cung cấp: API key (mã hóa bằng [SecretBox]), model, bật/tắt và thứ tự ưu tiên.
 * Chỉ key được mã hóa; các giá trị còn lại không nhạy cảm.
 */
class ProviderSettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val box = SecretBox()

    fun apiKey(id: ProviderId): String? =
        prefs.getString(keyName(id), null)?.let { box.decrypt(it) }?.takeIf { it.isNotBlank() }

    fun model(id: ProviderId): String =
        prefs.getString(modelName(id), null)?.takeIf { it.isNotBlank() } ?: id.defaultModel

    fun enabled(id: ProviderId): Boolean = prefs.getBoolean(enabledName(id), false)

    /** Thứ tự ưu tiên. Nhà cung cấp chưa có trong danh sách đã lưu sẽ nằm cuối. */
    fun order(): List<ProviderId> {
        val saved = prefs.getString(KEY_ORDER, null).orEmpty()
            .split(",")
            .mapNotNull { name -> ProviderId.entries.firstOrNull { it.name == name } }
        return (saved + ProviderId.entries.filter { it !in saved }).distinct()
    }

    /** Lưu key đã trim. Lần đầu có key thì tự bật nhà cung cấp. */
    fun saveKey(id: ProviderId, key: String) {
        val editor = prefs.edit().putString(keyName(id), box.encrypt(key.trim()))
        if (!prefs.contains(enabledName(id))) editor.putBoolean(enabledName(id), true)
        editor.apply()
    }

    /** Xóa key và tắt nhà cung cấp để không bị chọn khi không có key. */
    fun clearKey(id: ProviderId) {
        prefs.edit().remove(keyName(id)).putBoolean(enabledName(id), false).apply()
    }

    fun setModel(id: ProviderId, model: String) {
        prefs.edit().putString(modelName(id), model.trim()).apply()
    }

    fun setEnabled(id: ProviderId, on: Boolean) {
        prefs.edit().putBoolean(enabledName(id), on).apply()
    }

    fun setOrder(list: List<ProviderId>) {
        prefs.edit().putString(KEY_ORDER, list.joinToString(",") { it.name }).apply()
    }

    private fun keyName(id: ProviderId) = "${id.prefKey}_api_key"
    private fun modelName(id: ProviderId) = "${id.prefKey}_model"
    private fun enabledName(id: ProviderId) = "${id.prefKey}_enabled"

    private companion object {
        // Giữ tên file cũ để cài đặt Gemini đã lưu vẫn đọc được.
        const val FILE = "ai_settings"
        const val KEY_ORDER = "provider_order"
    }
}
