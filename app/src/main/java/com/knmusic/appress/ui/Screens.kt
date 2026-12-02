package com.knmusic.appress.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.knmusic.appress.AppContainer
import com.knmusic.appress.core.MonitorState
import com.knmusic.appress.core.QuestionHistory
import com.knmusic.appress.settings.ThemeMode
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val TimeFormat = DateTimeFormatter.ofPattern("HH:mm dd/MM")

@Composable
internal fun HistoryScreen(onBack: () -> Unit) {
    val history by AppContainer.history.entries.collectAsStateWithLifecycle()
    ScreenFrame(title = "Lịch sử (${history.size})", onBack = onBack) {
        if (history.isEmpty()) {
            EmptyState("Chưa có câu nào được giải. Khi AI trả lời, câu và đáp án sẽ hiện ở đây.")
        } else {
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(history, key = { it.fingerprint }) { entry -> HistoryItem(entry) }
            }
        }
    }
}

@Composable
private fun HistoryItem(entry: QuestionHistory.Entry) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                entry.question,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Đáp án ${entry.answer.answer}",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.tertiary,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    TimeFormat.format(Instant.ofEpochMilli(entry.solvedAtMillis).atZone(ZoneId.systemDefault())),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun PerformanceScreen(onBack: () -> Unit) {
    val state by MonitorState.state.collectAsStateWithLifecycle()
    val answered by AppContainer.history.entries.collectAsStateWithLifecycle()
    ScreenFrame(title = "Hiệu năng", onBack = onBack) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionCard(title = "Lần gần nhất") {
                if (state.lastTotalMs == null) {
                    Text(
                        "Chưa có số liệu. Bắt đầu giám sát và chờ một câu hỏi hiện trên màn hình.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.size(8.dp))
                }
                MetricRow("Nhận diện chữ (OCR)", state.lastOcrMs)
                MetricRow("AI trả lời", state.lastAiMs)
                MetricRow("Tổng từ lúc thấy câu hỏi", state.lastTotalMs)
            }
            SectionCard(title = "Ghi chú") {
                Text(
                    "Số liệu đo trên máy này. Thời gian AI phụ thuộc mạng và tốc độ của nhà cung cấp.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    "Đã giải ${answered.size} câu trong bộ nhớ hiện tại.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun AppearanceScreen(onBack: () -> Unit) {
    val settings by AppContainer.ui.state.collectAsStateWithLifecycle()
    val ui = AppContainer.ui
    ScreenFrame(title = "Giao diện", onBack = onBack) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionCard(title = "Chế độ hiển thị") {
                ChoiceRow(
                    options = listOf(ThemeMode.SYSTEM to "Theo máy", ThemeMode.LIGHT to "Sáng", ThemeMode.DARK to "Tối"),
                    selected = settings.themeMode,
                    onSelect = { mode -> ui.update { it.copy(themeMode = mode) } },
                )
            }
            SectionCard(title = "Màu nhấn") {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Accents.forEachIndexed { index, accent ->
                        val selected = index == settings.accent
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(accent.light)
                                .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                                .selectable(
                                    selected = selected,
                                    onClick = { ui.update { it.copy(accent = index) } },
                                    role = Role.RadioButton,
                                )
                                .semantics { contentDescription = accent.name },
                        )
                    }
                }
            }
            SectionCard(title = "Cỡ chữ") {
                ChoiceRow(
                    options = listOf(0 to "Nhỏ", 1 to "Vừa", 2 to "Lớn"),
                    selected = settings.fontStep,
                    onSelect = { step -> ui.update { it.copy(fontStep = step) } },
                )
            }
        }
    }
}

@Composable
internal fun AutoAnswerScreen(onBack: () -> Unit) {
    val settings by AppContainer.ui.state.collectAsStateWithLifecycle()
    ScreenFrame(title = "Tự động trả lời", onBack = onBack) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionCard(title = "Trả lời tự động") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Gọi AI khi phát hiện câu hỏi", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Khi tắt, app vẫn nhận diện câu hỏi nhưng không gọi AI.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.size(12.dp))
                    Switch(
                        checked = settings.autoAnswer,
                        onCheckedChange = { on -> AppContainer.ui.update { it.copy(autoAnswer = on) } },
                    )
                }
            }
            SectionCard(title = "Cách giám sát") {
                Text(
                    "Khi màn hình đổi, app chụp khoảng 4 khung mỗi giây trong 2 giây, sau đó giảm xuống khoảng 2 khung mỗi giây.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    "OCR chỉ chạy khi màn hình đổi. Câu đang hiện dở được chờ 400 ms trước khi gửi AI.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    "Mỗi câu chỉ gửi AI một lần. Câu đã giải được lấy từ bộ nhớ đệm.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun <T> ChoiceRow(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (value, label) ->
            FilterChip(selected = value == selected, onClick = { onSelect(value) }, label = { Text(label) })
        }
    }
}

@Composable
private fun MetricRow(label: String, ms: Long?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(
            ms?.let { "$it ms" } ?: "—",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun EmptyState(text: String) {
    Text(
        text,
        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}
