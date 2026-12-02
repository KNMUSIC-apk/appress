package com.knmusic.appress.ui

import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.knmusic.appress.AppContainer
import com.knmusic.appress.accessibility.AutoSelectAccessibilityService
import com.knmusic.appress.capture.ScreenCaptureService
import com.knmusic.appress.core.AutoSelectLog
import com.knmusic.appress.core.MonitorState
import com.knmusic.appress.core.MonitorStatus
import com.knmusic.appress.core.SelectMode
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val LogTime = DateTimeFormatter.ofPattern("HH:mm:ss")

@Composable
internal fun AutoSelectScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = AppContainer.autoSelect
    val settings by prefs.state.collectAsStateWithLifecycle()
    val log by AppContainer.autoLog.entries.collectAsStateWithLifecycle()
    val monitor by MonitorState.state.collectAsStateWithLifecycle()
    var connected by remember { mutableStateOf(AutoSelectAccessibilityService.isConnected) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { connected = AutoSelectAccessibilityService.isConnected }
    val monitoring = monitor.status != MonitorStatus.IDLE

    ScreenFrame(title = "Tự chọn đáp án", onBack = onBack) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionCard(title = "Quyền trợ năng") {
                Hint(
                    if (connected) {
                        "Đã bật. Auto Select có thể gửi cú chạm."
                    } else {
                        "Chưa bật. Auto Select không chạm đáp án nào cho đến khi bạn bật dịch vụ trong cài đặt trợ năng."
                    },
                )
                Spacer(Modifier.size(8.dp))
                PressableButton(
                    text = "Mở cài đặt trợ năng",
                    onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            SectionCard(title = "Bật tự chọn") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Bật Auto Select", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = settings.enabled, onCheckedChange = { on -> prefs.update { it.copy(enabled = on) } })
                }
                Hint(
                    when {
                        settings.enabled && !connected -> "Đang bật nhưng chưa có quyền trợ năng, nên sẽ không chạm đáp án."
                        settings.enabled -> "Đang bật. Chỉ chạm sau khi bạn chọn vùng câu hỏi và AI trả lời xong."
                        else -> "Đang tắt. Đáp án vẫn hiện như bình thường."
                    },
                )
            }

            SectionCard(title = "Chế độ") {
                ChoiceRow(
                    options = listOf(
                        SelectMode.CONFIRM to "Xác nhận",
                        SelectMode.AUTO to "Tự động",
                        SelectMode.MANUAL to "Chỉ hiển thị",
                    ),
                    selected = settings.mode,
                    onSelect = { mode -> prefs.update { it.copy(mode = mode) } },
                )
                Hint(modeHint(settings.mode))
            }

            if (settings.mode == SelectMode.AUTO) {
                SectionCard(title = "Ngưỡng tin cậy") {
                    ChoiceRow(
                        options = listOf(60 to "60%", 75 to "75%", 90 to "90%"),
                        selected = settings.thresholdPercent,
                        onSelect = { t -> prefs.update { it.copy(thresholdPercent = t) } },
                    )
                    Hint("Điểm = độ tin cậy của AI × độ khớp chữ trên màn hình. Dưới ngưỡng thì chỉ hỏi lại, không tự chạm.")
                }
            }

            SectionCard(title = "Độ trễ trước khi tự chạm") {
                ChoiceRow(
                    options = listOf(0L to "Ngay", 1_000L to "1 giây", 2_000L to "2 giây", 3_000L to "3 giây"),
                    selected = settings.delayMs,
                    onSelect = { ms -> prefs.update { it.copy(delayMs = ms) } },
                )
                Hint("Chỉ áp dụng ở chế độ Tự động. Trong lúc đếm ngược, bạn có thể bấm Dừng tự chọn.")
            }

            SectionCard(title = "Kiểm tra và dừng") {
                Hint("Kiểm tra tọa độ: khoanh câu hỏi để xem vòng tròn đánh dấu vị trí đáp án. Không chạm vào màn hình.")
                Spacer(Modifier.size(8.dp))
                PressableButton(
                    text = "Kiểm tra tọa độ",
                    onClick = {
                        if (monitoring) {
                            ScreenCaptureService.send(context, ScreenCaptureService.ACTION_TEST_SCAN)
                        } else {
                            Toast.makeText(context, "Bấm Bắt đầu realtime trước", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.size(8.dp))
                PressableButton(
                    text = "Dừng khẩn cấp và tắt Auto Select",
                    onClick = {
                        prefs.update { it.copy(enabled = false) }
                        ScreenCaptureService.send(context, ScreenCaptureService.ACTION_AUTO_STOP)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    destructive = true,
                )
            }

            SectionCard(title = "Lịch sử tự chọn") {
                if (log.isEmpty()) {
                    Hint("Chưa có lần tự chọn nào.")
                } else {
                    log.forEach { entry -> LogRow(entry) }
                }
            }
        }
    }
}

private fun modeHint(mode: SelectMode): String = when (mode) {
    SelectMode.CONFIRM -> "Hiện đáp án và nút Chọn đáp án. Chỉ chạm khi bạn bấm."
    SelectMode.AUTO -> "Tự chạm sau độ trễ khi đạt ngưỡng. Dưới ngưỡng thì chỉ hỏi lại."
    SelectMode.MANUAL -> "Chỉ hiện đáp án, không chạm vào màn hình."
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun LogRow(entry: AutoSelectLog.Entry) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                entry.label?.let { "Đáp án $it · " }.orEmpty() + entry.outcome.label,
                modifier = Modifier.weight(1f),
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                LogTime.format(Instant.ofEpochMilli(entry.atMillis).atZone(ZoneId.systemDefault())),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (entry.question.isNotBlank()) {
            Text(entry.question, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        }
        Text(
            entry.detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
