package com.knmusic.appress.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.knmusic.appress.ai.GeminiProvider

/**
 * Key Gemini do người dùng nhập. Được mã hóa bằng Android Keystore, chỉ nằm trên máy này.
 * Không ghi key ra log, không đưa vào APK hay mã nguồn.
 */
class ApiKeyStore(context: Context) {
    private val prefs: SharedPreferences by lazy {
        EncryptedSharedPreferences.create(
            context,
            FILE,
            MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    val apiKey: String?
        get() = prefs.getString(KEY_API, null)?.takeIf { it.isNotBlank() }

    val model: String
        get() = prefs.getString(KEY_MODEL, null)?.takeIf { it.isNotBlank() } ?: GeminiProvider.DEFAULT_MODEL

    fun save(apiKey: String, model: String) {
        prefs.edit()
            .putString(KEY_API, apiKey.trim())
            .putString(KEY_MODEL, model.trim())
            .apply()
    }

    fun clearKey() {
        prefs.edit().remove(KEY_API).apply()
    }

    private companion object {
        const val FILE = "ai_settings"
        const val KEY_API = "gemini_api_key"
        const val KEY_MODEL = "gemini_model"
    }
}
