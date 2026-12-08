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
     * Mỗi nhà cung cấp tối đa khoảng 10 giây (4 giây kết nối, 6 giây chờ đọc). Chuỗi đã tự chuyển
     * sang nhà cung cấp kế tiếp nên không thử lại cả chuỗi; 20 giây là chốt an toàn cho mỗi lượt.
     * Lượt thử lại bắt đầu từ nhà cung cấp kế tiếp trong danh sách đã bật.
     */
    val ai: AiClient by lazy {
        AiClient(
            providerFor = { attempt ->
                ProviderChain({ providers.activeEntries().rotatedFrom(attempt) }, health)
            },
            timeoutMs = 20_000,
            retries = 2,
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
