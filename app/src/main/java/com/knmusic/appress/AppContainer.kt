package com.knmusic.appress

import android.content.Context
import com.knmusic.appress.ai.ProviderChain
import com.knmusic.appress.ai.ProviderHealth
import com.knmusic.appress.ai.ProviderManager
import com.knmusic.appress.ai.rotatedFrom
import com.knmusic.appress.core.AiClient
import com.knmusic.appress.core.AutoSelectLog
import com.knmusic.appress.core.QuestionDetector
import com.knmusic.appress.core.QuestionHistory
import com.knmusic.appress.settings.AutoSelectPrefs
import com.knmusic.appress.settings.ProviderSettingsStore
import com.knmusic.appress.settings.UiPrefs

/** Khởi tạo thủ công các thành phần dùng chung. Đủ cho app nhỏ này, không cần DI framework. */
object AppContainer {
    val detector = QuestionDetector()
    val history = QuestionHistory()
    val health = ProviderHealth()
    val autoLog = AutoSelectLog()

    lateinit var providers: ProviderManager
        private set

    lateinit var ui: UiPrefs
        private set

    lateinit var autoSelect: AutoSelectPrefs
        private set

    /**
     * Ngân sách AI tối đa 7 giây cho cả lượt (kể cả thử lại), để cộng với chụp và OCR nằm dưới 10 giây.
     * Chuỗi đã tự chuyển sang nhà cung cấp kế tiếp; lượt thử lại bắt đầu từ nhà cung cấp kế tiếp trong danh sách đã bật.
     */
    val ai: AiClient by lazy {
        AiClient(
            providerFor = { attempt ->
                ProviderChain({ providers.activeEntries().rotatedFrom(attempt) }, health)
            },
            timeoutMs = 7_000,
            retries = 2,
            retryDelayMs = 300,
            budgetMs = 7_000,
        )
    }

    fun init(context: Context) {
        if (!::providers.isInitialized) {
            providers = ProviderManager(ProviderSettingsStore(context.applicationContext), health)
        }
        if (!::ui.isInitialized) ui = UiPrefs(context)
        if (!::autoSelect.isInitialized) autoSelect = AutoSelectPrefs(context)
    }
}
