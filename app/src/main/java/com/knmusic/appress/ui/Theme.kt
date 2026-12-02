package com.knmusic.appress.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.knmusic.appress.AppContainer
import com.knmusic.appress.settings.ThemeMode

/** Màu nhấn: mỗi màu có sắc độ riêng cho nền sáng và nền tối. */
internal class Accent(val name: String, val light: Color, val dark: Color)

internal val Accents = listOf(
    Accent("Xanh ngọc", Color(0xFF2F5D62), Color(0xFF8CC7C9)),
    Accent("Chàm", Color(0xFF3F51B5), Color(0xFFA8B5FF)),
    Accent("Hồng", Color(0xFFA33A5C), Color(0xFFFFB1C8)),
    Accent("Hổ phách", Color(0xFF8D5A00), Color(0xFFF2C078)),
    Accent("Lục", Color(0xFF2E6B3A), Color(0xFF9ED8A6)),
)

/** Hệ số cỡ chữ cho các bước Nhỏ, Vừa, Lớn. */
internal val FontScales = floatArrayOf(0.9f, 1f, 1.15f)

// Bảng nền: xanh thông đậm làm nền thương hiệu, hổ phách làm màu đáp án để nổi bật.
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

private fun schemeFor(dark: Boolean, accent: Accent): ColorScheme {
    val base = if (dark) DarkColors else LightColors
    val primary = if (dark) accent.dark else accent.light
    return base.copy(
        primary = primary,
        onPrimary = if (dark) Color(0xFF0B1A1C) else Color.White,
        primaryContainer = primary.copy(alpha = 0.18f).compositeOver(base.surface),
        onPrimaryContainer = base.onSurface,
    )
}

@Composable
internal fun AppressTheme(content: @Composable () -> Unit) {
    val settings by AppContainer.ui.state.collectAsStateWithLifecycle()
    val dark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val accent = Accents[settings.accent.coerceIn(0, Accents.lastIndex)]
    val fontScale = FontScales[settings.fontStep.coerceIn(0, FontScales.lastIndex)]
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * fontScale)) {
        MaterialTheme(colorScheme = schemeFor(dark, accent), content = content)
    }
}

/** Khung chung cho các màn phụ: tiêu đề, nút quay lại, nội dung giới hạn bề rộng trên máy tính bảng. */
@Composable
internal fun ScreenFrame(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().systemBarsPadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.widthIn(max = 640.dp).fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        title,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    TextButton(onClick = onBack) { Text("Quay lại") }
                }
                content()
            }
        }
    }
}
