package com.knmusic.appress.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.knmusic.appress.AppContainer
import com.knmusic.appress.capture.ScreenCaptureService
import com.knmusic.appress.core.MonitorState
import com.knmusic.appress.core.MonitorStatus
import com.knmusic.appress.core.MonitorUiState
import com.knmusic.appress.core.QuestionHistory
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppressTheme {
                AppRoot()
            }
        }
    }
}

// Bảng màu: xanh thông đậm làm nền thương hiệu, hổ phách làm màu đáp án để nổi bật.
private val LightColors = lightColorScheme(
    primary = Color(0xFF2F5D62),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCFE6E2),
    onPrimaryContainer = Color(0xFF0B2C30),
    tertiary = Color(0xFFB7791F),
    background = Color(0xFFF6F4EF),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFEDEAE3),
    onSurface = Color(0xFF1A2226),
    onSurfaceVariant = Color(0xFF55636A),
    error = Color(0xFFB3261E),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8CC7C9),
    onPrimary = Color(0xFF00363A),
    primaryContainer = Color(0xFF1E4A4E),
    onPrimaryContainer = Color(0xFFCFE6E2),
    tertiary = Color(0xFFF2C078),
    background = Color(0xFF0F1417),
    surface = Color(0xFF171E22),
    surfaceVariant = Color(0xFF222B30),
    onSurface = Color(0xFFE6ECEE),
    onSurfaceVariant = Color(0xFF9AA8AE),
    error = Color(0xFFF2B8B5),
)

@Composable
private fun AppressTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}

private val EaseOutStrong = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

@Composable
private fun AppRoot() {
    var showSettings by rememberSaveable { mutableStateOf(false) }
    if (showSettings) {
        SettingsScreen(onBack = { showSettings = false })
    } else {
        MainScreen(onOpenSettings = { showSettings = true })
    }
}

@Composable
private fun MainScreen(onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val state by MonitorState.state.collectAsStateWithLifecycle()
    val history by AppContainer.history.entries.collectAsStateWithLifecycle()
    val hasKey = remember { AppContainer.providers.hasUsable() }
    var canDrawOverlay by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        canDrawOverlay = Settings.canDrawOverlays(context)
    }

    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val captureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            ScreenCaptureService.start(context, result.resultCode, data)
        } else {
            Toast.makeText(context, "Bạn đã từ chối quyền chụp màn hình", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val startedAt = state.startedAtMillis
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(startedAt) {
        while (startedAt != null) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Header(onOpenSettings = onOpenSettings)
            StatusCard(state, startedAt?.let { now - it } ?: 0L)
            ControlRow(
                status = state.status,
                onStart = {
                    if (hasKey) {
                        captureLauncher.launch(context.getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
                    } else {
                        Toast.makeText(context, "Bật nhà cung cấp AI và nhập API key trước", Toast.LENGTH_SHORT).show()
                        onOpenSettings()
                    }
                },
                onPauseToggle = {
                    ScreenCaptureService.send(
                        context,
                        if (state.status == MonitorStatus.PAUSED) ScreenCaptureService.ACTION_RESUME else ScreenCaptureService.ACTION_PAUSE,
                    )
                },
                onStop = { ScreenCaptureService.send(context, ScreenCaptureService.ACTION_STOP) },
            )
            if (!canDrawOverlay) {
                OverlayPermissionCard(onGrant = {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                    )
                })
            }
            if (!hasKey) AiKeyCard(onOpenSettings = onOpenSettings)
            QuestionCard(state)
            AnswerCard(state)
            HistoryCard(history)
        }
    }
}

@Composable
private fun Header(onOpenSettings: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            Text("AI", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text("AI Solver", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text(
                "Tự động tìm và giải câu hỏi trên màn hình",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onOpenSettings) { Text("Cài đặt") }
    }
}

@Composable
private fun StatusCard(state: MonitorUiState, elapsedMillis: Long) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val statusLabel = when (state.status) {
                MonitorStatus.IDLE -> "Chưa bắt đầu"
                MonitorStatus.RUNNING -> "Đang giám sát"
                MonitorStatus.PAUSED -> "Đã tạm dừng"
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(statusLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                if (state.status != MonitorStatus.IDLE) {
                    Text(formatDuration(elapsedMillis), style = MaterialTheme.typography.titleMedium)
                }
            }
            Text(
                "Kết nối AI: ${state.aiMessage}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ControlRow(
    status: MonitorStatus,
    onStart: () -> Unit,
    onPauseToggle: () -> Unit,
    onStop: () -> Unit,
) {
    when (status) {
        MonitorStatus.IDLE -> PressableButton(text = "Bắt đầu realtime", onClick = onStart, modifier = Modifier.fillMaxWidth())
        MonitorStatus.RUNNING, MonitorStatus.PAUSED -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val pausedNow = status == MonitorStatus.PAUSED
            PressableButton(
                text = if (pausedNow) "Tiếp tục" else "Tạm dừng",
                onClick = onPauseToggle,
                modifier = Modifier.weight(1f),
            )
            PressableButton(
                text = "Dừng",
                onClick = onStop,
                modifier = Modifier.weight(1f),
                destructive = true,
            )
        }
    }
}

@Composable
internal fun PressableButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    destructive: Boolean = false,
) {
    val source = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        modifier = modifier.height(52.dp).pressScale(source),
        interactionSource = source,
        shape = RoundedCornerShape(16.dp),
        colors = if (destructive) {
            ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
        } else {
            ButtonDefaults.buttonColors()
        },
    ) {
        Text(text, fontWeight = FontWeight.SemiBold)
    }
}

/** Co nhẹ khi nhấn (0.97) để nút phản hồi ngay lập tức; thời gian ngắn, không dùng hiệu ứng nặng. */
@Composable
private fun Modifier.pressScale(source: MutableInteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = tween(durationMillis = 160, easing = EaseOutStrong),
        label = "press-scale",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
private fun OverlayPermissionCard(onGrant: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Cần quyền hiển thị trên ứng dụng khác để hiện đáp án nổi.",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            TextButton(onClick = onGrant) { Text("Cấp quyền") }
        }
    }
}

@Composable
private fun QuestionCard(state: MonitorUiState) {
    SectionCard(title = "Câu hỏi mới nhất") {
        Text(
            state.latestQuestion ?: "Chưa phát hiện câu hỏi nào",
            style = MaterialTheme.typography.bodyLarge,
            color = if (state.latestQuestion == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            maxLines = 6,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AnswerCard(state: MonitorUiState) {
    SectionCard(title = "Đáp án") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                state.latestAnswer?.answer ?: if (state.solving) "" else "—",
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.tertiary,
            )
            if (state.solving) {
                Spacer(Modifier.width(12.dp))
                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Đang giải…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        state.latestAnswer?.explanation?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun HistoryCard(history: List<QuestionHistory.Entry>) {
    SectionCard(title = "Lịch sử (${history.size})") {
        if (history.isEmpty()) {
            Text("Chưa có câu nào được giải.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        history.take(10).forEach { entry ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    entry.question,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.width(12.dp))
                Text(entry.answer.answer, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.tertiary)
            }
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(18.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun AiKeyCard(onOpenSettings: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Chưa bật nhà cung cấp AI nào có API key. Thêm key trong Cài đặt để AI trả lời.",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            TextButton(onClick = onOpenSettings) { Text("Cài đặt") }
        }
    }
}

private fun formatDuration(millis: Long): String {
    val total = (millis.coerceAtLeast(0L)) / 1_000
    return "%02d:%02d:%02d".format(total / 3_600, (total % 3_600) / 60, total % 60)
}
