package com.knmusic.appress

import com.knmusic.appress.ai.GeminiProvider
import com.knmusic.appress.core.AiClient
import com.knmusic.appress.core.QuestionDetector
import com.knmusic.appress.core.QuestionHistory

/** Khởi tạo thủ công các thành phần dùng chung. Đủ cho app nhỏ này, không cần DI framework. */
object AppContainer {
    val detector = QuestionDetector()
    val history = QuestionHistory()
    val ai: AiClient by lazy { AiClient(GeminiProvider()) }
}
