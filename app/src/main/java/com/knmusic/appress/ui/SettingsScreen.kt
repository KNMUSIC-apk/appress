package com.knmusic.appress.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.knmusic.appress.AppContainer
import com.knmusic.appress.ai.Health
import com.knmusic.appress.ai.HealthStatus
import com.knmusic.appress.ai.ModelCatalog
import com.knmusic.appress.ai.ProviderId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private const val MODEL_PREVIEW = 30

/** Một dòng cấu hình. Chỉ giữ 4 ký tự cuối của key để hiển thị; key đầy đủ không nằm trong UI state. */
private data class ProviderRow(val id: ProviderId, val enabled: Boolean, val keyTail: String?) {
    val hasKey: Boolean get() = keyTail != null
}

private enum class Tone { NEUTRAL, GOOD, WARN, BAD }

@Composable
internal fun SettingsScreen(onBack: () -> Unit) {
    val manager = AppContainer.providers
    val scope = rememberCoroutineScope()
    val healthMap by AppContainer.health.flow.collectAsStateWithLifecycle()
    var version by remember { mutableIntStateOf(0) }
    val rows = remember(version) {
        manager.store.order().map { id ->
            ProviderRow(id, manager.store.enabled(id), manager.store.apiKey(id)?.takeLast(4))
        }
    }
    val ready = rows.filter { it.enabled && it.hasKey }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Cài đặt",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                TextButton(onClick = onBack) { Text("Quay lại") }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Thứ tự sử dụng",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        if (ready.isEmpty()) {
                            "Chưa có nhà cung cấp nào sẵn sàng. Bật một nhà cung cấp và nhập API key."
                        } else {
                            ready.joinToString("  →  ") { it.id.label }
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Khi nhà cung cấp đầu lỗi, hết quota hoặc không phản hồi, app tự chuyển sang nhà cung cấp kế tiếp.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            rows.forEachIndexed { index, row ->
                ProviderCard(
                    row = row,
                    position = index,
                    count = rows.size,
                    health = healthMap[row.id] ?: Health(),
                    scope = scope,
                    onChanged = { version++ },
                    onMove = { delta ->
                        val ids = rows.map { it.id }.toMutableList()
                        val target = index + delta
                        if (target in ids.indices) {
                            val moved = ids.removeAt(index)
                            ids.add(target, moved)
                            manager.store.setOrder(ids)
                            version++
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun ProviderCard(
    row: ProviderRow,
    position: Int,
    count: Int,
    health: Health,
    scope: CoroutineScope,
    onChanged: () -> Unit,
    onMove: (Int) -> Unit,
) {
    val manager = AppContainer.providers
    val store = manager.store
    val id = row.id
    var expanded by rememberSaveable(id.name) { mutableStateOf(false) }
    var keyInput by rememberSaveable(id.name) { mutableStateOf("") }
    var modelInput by rememberSaveable(id.name) { mutableStateOf(store.model(id)) }
    var showKey by rememberSaveable(id.name) { mutableStateOf(false) }
    var message by rememberSaveable(id.name) { mutableStateOf<String?>(null) }
    var testing by remember(id.name) { mutableStateOf(false) }
    var models by remember(id.name) { mutableStateOf<List<String>>(emptyList()) }
    var loadingModels by remember(id.name) { mutableStateOf(false) }
    val (statusText, tone) = statusOf(row, health)
    val limitText = health.limit
        ?: if (row.hasKey && health.status == HealthStatus.OK) "Nhà cung cấp không trả thông tin giới hạn" else null

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(id.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        positionLabel(position),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(statusText, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = tone.color())
            }
            Text(
                detailText(row, health),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            limitText?.let {
                Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Bật", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = row.enabled && row.hasKey,
                    onCheckedChange = {
                        store.setEnabled(id, it)
                        onChanged()
                    },
                    enabled = row.hasKey,
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { onMove(-1) }, enabled = position > 0) { Text("Lên") }
                TextButton(onClick = { onMove(1) }, enabled = position < count - 1) { Text("Xuống") }
            }

            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Thu gọn" else "Cấu hình")
            }

            if (expanded) {
                OutlinedTextField(
                    value = keyInput,
                    onValueChange = { keyInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("API key") },
                    supportingText = {
                        Text(if (row.hasKey) "Đã lưu: ••••${row.keyTail}" else "Chưa có key. Dán key rồi bấm Lưu.")
                    },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        TextButton(onClick = { showKey = !showKey }) { Text(if (showKey) "Ẩn" else "Hiện") }
                    },
                    shape = RoundedCornerShape(14.dp),
                )
                OutlinedTextField(
                    value = modelInput,
                    onValueChange = { modelInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Model") },
                    supportingText = { Text("Mặc định: ${id.defaultModel}") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                )
                TextButton(
                    enabled = !loadingModels,
                    onClick = {
                        val key = keyInput.trim().ifEmpty { store.apiKey(id).orEmpty() }
                        if (key.isEmpty()) {
                            message = "Nhập API key trước khi tải danh sách"
                        } else {
                            loadingModels = true
                            scope.launch {
                                try {
                                    models = ModelCatalog.fetch(id, key)
                                    message = "Đã tải ${models.size} model"
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    message = e.message ?: "Không tải được danh sách model"
                                } finally {
                                    loadingModels = false
                                }
                            }
                        }
                    },
                ) {
                    Text(if (loadingModels) "Đang tải danh sách…" else "Tải danh sách model")
                }
                if (models.isNotEmpty()) {
                    Column {
                        models.take(MODEL_PREVIEW).forEach { name ->
                            FilterChip(
                                selected = name == modelInput,
                                onClick = { modelInput = name },
                                label = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.padding(vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        "Hiển thị ${minOf(MODEL_PREVIEW, models.size)} trên ${models.size} model. Chạm để chọn.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                PressableButton(
                    text = "Lưu",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val newKey = keyInput.trim()
                        if (newKey.isEmpty() && !row.hasKey) {
                            message = "Nhập API key trước khi lưu"
                        } else {
                            runCatching {
                                if (newKey.isNotEmpty()) manager.saveKey(id, newKey)
                                store.setModel(id, modelInput)
                            }.onSuccess {
                                keyInput = ""
                                message = "Đã lưu"
                                onChanged()
                            }.onFailure {
                                message = "Không lưu được trên máy này"
                            }
                        }
                    },
                )
                PressableButton(
                    text = if (testing) "Đang kiểm tra…" else "Kiểm tra kết nối",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        if (!testing) {
                            testing = true
                            message = "Đang gửi yêu cầu tới ${id.label}…"
                            scope.launch {
                                try {
                                    message = manager.test(id, keyInput, modelInput)
                                } finally {
                                    testing = false
                                    onChanged()
                                }
                            }
                        }
                    },
                )
                if (row.hasKey) {
                    PressableButton(
                        text = "Xóa key",
                        modifier = Modifier.fillMaxWidth(),
                        destructive = true,
                        onClick = {
                            manager.clearKey(id)
                            keyInput = ""
                            message = "Đã xóa key khỏi máy"
                            onChanged()
                        },
                    )
                }
                message?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun positionLabel(position: Int): String = when (position) {
    0 -> "Chính"
    1 -> "Phụ"
    else -> "Dự phòng"
}

private fun statusOf(row: ProviderRow, health: Health): Pair<String, Tone> = when {
    !row.hasKey -> "Chưa có key" to Tone.NEUTRAL
    !row.enabled -> "Đã tắt" to Tone.NEUTRAL
    health.status == HealthStatus.OK -> "Hoạt động" to Tone.GOOD
    health.status == HealthStatus.RATE_LIMITED -> "Hết quota" to Tone.WARN
    health.status == HealthStatus.UNAVAILABLE -> "Không phản hồi" to Tone.WARN
    health.status == HealthStatus.INVALID_KEY -> "Key sai" to Tone.BAD
    health.status == HealthStatus.ERROR -> "Lỗi" to Tone.BAD
    else -> "Chưa kiểm tra" to Tone.NEUTRAL
}

private fun detailText(row: ProviderRow, health: Health): String = when {
    !row.hasKey -> "Nhập API key để bật nhà cung cấp này."
    health.status == HealthStatus.UNTESTED -> "Chưa kiểm tra. Bấm Kiểm tra kết nối sau khi cấu hình."
    else -> health.message
}

@Composable
private fun Tone.color() = when (this) {
    Tone.GOOD -> MaterialTheme.colorScheme.primary
    Tone.WARN -> MaterialTheme.colorScheme.tertiary
    Tone.BAD -> MaterialTheme.colorScheme.error
    Tone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
}
