package com.knmusic.appress

import android.Manifest
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.rule.GrantPermissionRule
import com.knmusic.appress.ui.MainActivity
import org.junit.Rule
import org.junit.Test

/**
 * Smoke test trên thiết bị/emulator: app khởi động, màn hình chính render đúng chữ Việt,
 * trạng thái ban đầu là chưa giám sát (có nút Bắt đầu realtime).
 *
 * Cấp sẵn quyền thông báo để hộp thoại xin quyền của Android không chiếm màn hình khi test.
 */
class MainScreenSmokeTest {
    @get:Rule(order = 0)
    val grantNotifications: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun launchShowsIdleMainScreen() {
        rule.onNodeWithText("AI Solver").assertExists()
        rule.onNodeWithText("Bắt đầu realtime").assertExists()
        rule.onNodeWithText("Chưa bắt đầu").assertExists()
    }
}
