package com.example.studymask.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.studymask.AutomationPhase
import com.example.studymask.AutomationSettings
import com.example.studymask.MaskMode
import kotlin.math.ceil

private val AutomationInk = Color(0xFF0F172A)
private val AutomationMuted = Color(0xFF64748B)
private val AutomationTeal = Color(0xFF0F766E)

@Composable
fun AutomationControlCard(
    running: Boolean,
    phase: AutomationPhase,
    nextRunInMs: Long?,
    lastResult: String,
    accessibilityConnected: Boolean,
    maskVisible: Boolean,
    maskMode: MaskMode,
    onToggle: () -> Unit,
) {
    val swiping = running && phase == AutomationPhase.SWIPING
    val title = when {
        swiping -> "自动滑动 · 正在滑动"
        running -> "自动滑动 · 运行中"
        else -> "自动滑动 · 已暂停"
    }
    val detail = when {
        swiping -> "遮罩已暂时让出，正在执行上滑、停顿、下滑；手势完成后自动恢复遮罩。"
        running && nextRunInMs != null -> {
            val seconds = ceil(nextRunInMs / 1000.0).toInt().coerceAtLeast(0)
            "下次滑动：约 $seconds 秒后" + when {
                maskVisible -> " · 到点先撤罩，滑完恢复"
                else -> " · 遮罩关闭时仍会滑动"
            }
        }
        running -> "准备下一次滑动…"
        !accessibilityConnected -> "自动滑动依赖无障碍手势服务；请先把它开启。"
        else -> "已暂停。它与遮罩开关相互独立；到点时会短暂撤下遮罩，滑完再恢复。"
    }
    val maskHint = when {
        !maskVisible -> null
        maskMode == MaskMode.ACCESSIBILITY_OVERLAY -> "遮罩：已开启（无障碍全覆盖）"
        maskMode == MaskMode.STANDARD_OVERLAY -> "遮罩：已开启（普通悬浮窗）"
        else -> "遮罩：暂时让出，结束后自动恢复"
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(22.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (running) Color(0xFF10B981) else Color(0xFF94A3B8)),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = AutomationInk,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = detail,
                style = MaterialTheme.typography.bodyMedium,
                color = AutomationMuted,
                lineHeight = 21.sp,
            )
            if (maskHint != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = maskHint,
                    style = MaterialTheme.typography.labelMedium,
                    color = AutomationTeal,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Spacer(modifier = Modifier.height(18.dp))
            Button(
                onClick = onToggle,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (running) Color(0xFF475569) else AutomationTeal,
                    contentColor = Color.White,
                ),
                contentPadding = PaddingValues(horizontal = 20.dp),
            ) {
                Text(
                    text = when {
                        running -> "暂停自动滑动"
                        !accessibilityConnected -> "先开启无障碍服务"
                        else -> "开始自动滑动"
                    },
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "最近一次：$lastResult",
                style = MaterialTheme.typography.labelMedium,
                color = AutomationMuted,
                lineHeight = 18.sp,
            )
        }
    }
}

@Composable
fun AutomationSettingsCard(
    settings: AutomationSettings,
    onSave: (AutomationSettings) -> Unit,
) {
    var draft by remember(settings) { mutableStateOf(settings.toDraft()) }
    val parsed = draft.toSettingsOrNull()
    val normalized = parsed?.normalized()
    val willAdjust = parsed != null && normalized != parsed

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = "自动滑动参数",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = AutomationInk,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "每轮先上滑、停顿，再沿原路下滑。位置和距离按整块屏幕的宽高百分比计算；保存后从下一轮开始生效。",
                style = MaterialTheme.typography.bodySmall,
                color = AutomationMuted,
                lineHeight = 19.sp,
            )
            Spacer(modifier = Modifier.height(14.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NumberField(
                    value = draft.intervalSeconds,
                    label = "周期间隔 秒",
                    onValueChange = { draft = draft.copy(intervalSeconds = it) },
                    modifier = Modifier.weight(1f),
                )
                NumberField(
                    value = draft.initialDelaySeconds,
                    label = "首次延迟 秒",
                    onValueChange = { draft = draft.copy(initialDelaySeconds = it) },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NumberField(
                    value = draft.centerXPercent,
                    label = "中心 X %",
                    onValueChange = { draft = draft.copy(centerXPercent = it) },
                    modifier = Modifier.weight(1f),
                )
                NumberField(
                    value = draft.centerYPercent,
                    label = "中心 Y %",
                    onValueChange = { draft = draft.copy(centerYPercent = it) },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NumberField(
                    value = draft.distancePercent,
                    label = "滑动距离 %",
                    onValueChange = { draft = draft.copy(distancePercent = it) },
                    modifier = Modifier.weight(1f),
                )
                NumberField(
                    value = draft.swipeDurationMs,
                    label = "单程时长 ms",
                    onValueChange = { draft = draft.copy(swipeDurationMs = it) },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NumberField(
                    value = draft.pauseBetweenSwipesMs,
                    label = "往返停顿 ms",
                    onValueChange = { draft = draft.copy(pauseBetweenSwipesMs = it) },
                    modifier = Modifier.weight(1f),
                )
                NumberField(
                    value = draft.settleDelayMs,
                    label = "让出等待 ms",
                    onValueChange = { draft = draft.copy(settleDelayMs = it) },
                    modifier = Modifier.weight(1f),
                )
            }

            if (willAdjust) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "部分数值超出安全范围，保存时会自动调整到可用范围。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFB45309),
                    lineHeight = 18.sp,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextButton(
                    onClick = { draft = AutomationSettings().toDraft() },
                    enabled = parsed != null,
                ) {
                    Text(text = "填入默认值", color = AutomationMuted)
                }
                Button(
                    onClick = {
                        val value = parsed ?: return@Button
                        val safe = value.normalized()
                        draft = safe.toDraft()
                        onSave(safe)
                    },
                    enabled = parsed != null,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(text = "保存参数", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun NumberField(
    value: String,
    label: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { next ->
            if (next.length <= 6 && next.all { it.isDigit() }) onValueChange(next)
        },
        label = { Text(text = label, fontSize = 12.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        shape = RoundedCornerShape(12.dp),
        textStyle = MaterialTheme.typography.bodyMedium,
        modifier = modifier,
    )
}

private data class SettingsDraft(
    val intervalSeconds: String,
    val initialDelaySeconds: String,
    val centerXPercent: String,
    val centerYPercent: String,
    val distancePercent: String,
    val swipeDurationMs: String,
    val pauseBetweenSwipesMs: String,
    val settleDelayMs: String,
)

private fun AutomationSettings.toDraft() = SettingsDraft(
    intervalSeconds = intervalSeconds.toString(),
    initialDelaySeconds = initialDelaySeconds.toString(),
    centerXPercent = centerXPercent.toString(),
    centerYPercent = centerYPercent.toString(),
    distancePercent = distancePercent.toString(),
    swipeDurationMs = swipeDurationMs.toString(),
    pauseBetweenSwipesMs = pauseBetweenSwipesMs.toString(),
    settleDelayMs = settleDelayMs.toString(),
)

private fun SettingsDraft.toSettingsOrNull(): AutomationSettings? {
    return AutomationSettings(
        intervalSeconds = intervalSeconds.toIntOrNull() ?: return null,
        initialDelaySeconds = initialDelaySeconds.toIntOrNull() ?: return null,
        centerXPercent = centerXPercent.toIntOrNull() ?: return null,
        centerYPercent = centerYPercent.toIntOrNull() ?: return null,
        distancePercent = distancePercent.toIntOrNull() ?: return null,
        swipeDurationMs = swipeDurationMs.toIntOrNull() ?: return null,
        pauseBetweenSwipesMs = pauseBetweenSwipesMs.toIntOrNull() ?: return null,
        settleDelayMs = settleDelayMs.toIntOrNull() ?: return null,
    )
}
