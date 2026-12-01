package com.knmusic.appress

import android.content.Context
import com.knmusic.appress.ai.ProviderChain
import com.knmusic.appress.ai.ProviderHealth
import com.knmusic.appress.ai.ProviderManager
import com.knmusic.appress.core.AiClient
import com.knmusic.appress.core.QuestionDetector
import com.knmusic.appress.core.QuestionHistory
import com.knmusic.appress.settings.ProviderSettingsStore

/** Khởi tạo thủ công các thành phần dùng chung. Đủ cho app nhỏ này, không cần DI framework. */
object AppContainer {
    val detector = QuestionDetector()
    val history = QuestionHistory()
    val health = ProviderHealth()

    lateinit var providers: ProviderManager
        private set

    /**
     * Thời gian chờ cho cả chuỗi (có thể thử vài nhà cung cấp). Không thử lại cả chuỗi vì
     * chuỗi đã tự chuyển sang nhà cung cấp kế tiếp.
     */
    val ai: AiClient by lazy {
        AiClient(ProviderChain({ providers.activeEntries() }, health), timeoutMs = 45_000, maxAttempts = 1)
    }

    fun init(context: Context) {
        if (!::providers.isInitialized) {
            providers = ProviderManager(ProviderSettingsStore(context.applicationContext), health)
        }
    }
}
