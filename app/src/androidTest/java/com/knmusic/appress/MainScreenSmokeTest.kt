package com.knmusic.appress

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.onNodeWithText
import com.knmusic.appress.ui.MainActivity
import org.junit.Rule
import org.junit.Test

/**
 * Smoke test trên thiết bị/emulator: app khởi động, màn hình chính render đúng chữ Việt,
 * trạng thái ban đầu là chưa giám sát (có nút Bắt đầu realtime).
 */
class MainScreenSmokeTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun launchShowsIdleMainScreen() {
        rule.onNodeWithText("AI Solver").assertExists()
        rule.onNodeWithText("Bắt đầu realtime").assertExists()
        rule.onNodeWithText("Chưa bắt đầu").assertExists()
    }
}
