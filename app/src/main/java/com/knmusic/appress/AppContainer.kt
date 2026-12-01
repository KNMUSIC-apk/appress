package com.knmusic.appress

import android.content.Context
import com.knmusic.appress.ai.GeminiProvider
import com.knmusic.appress.core.AiClient
import com.knmusic.appress.core.QuestionDetector
import com.knmusic.appress.core.QuestionHistory
import com.knmusic.appress.settings.ApiKeyStore

/** Khởi tạo thủ công các thành phần dùng chung. Đủ cho app nhỏ này, không cần DI framework. */
object AppContainer {
    val detector = QuestionDetector()
    val history = QuestionHistory()

    lateinit var keys: ApiKeyStore
        private set

    val gemini: GeminiProvider by lazy { GeminiProvider(apiKey = { keys.apiKey }, model = { keys.model }) }
    val ai: AiClient by lazy { AiClient(gemini) }

    fun init(context: Context) {
        if (!::keys.isInitialized) keys = ApiKeyStore(context.applicationContext)
    }
}
