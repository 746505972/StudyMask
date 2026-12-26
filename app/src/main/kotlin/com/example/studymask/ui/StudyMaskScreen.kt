package com.example.studymask.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.studymask.AutomationSettingsStore
import com.example.studymask.MaskRuntime
import com.example.studymask.MaskMode
import com.example.studymask.MaskService

private val Ink = Color(0xFF0F172A)
private val MutedInk = Color(0xFF64748B)
private val Teal = Color(0xFF0F766E)

@Composable
fun StudyMaskScreen(resumeTick: Int) {
    val context = LocalContext.current
    val maskVisible by MaskRuntime.maskVisible.collectAsState()
    val serviceRunning by MaskRuntime.serviceRunning.collectAsState()
    val accessibilityConnected by MaskRuntime.accessibilityConnected.collectAsState()
    val maskMode by MaskRuntime.maskMode.collectAsState()
    val automationRunning by MaskRuntime.automationRunning.collectAsState()
    val automationPhase by MaskRuntime.automationPhase.collectAsState()
    val automationNextRunInMs by MaskRuntime.automationNextRunInMs.collectAsState()
    val automationLastResult by MaskRuntime.automationLastResult.collectAsState()
    val automationSettings by AutomationSettingsStore.settings.collectAsState()

    var hasOverlayPermission by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var hasNotificationPermission by remember { mutableStateOf(hasNotificationPermission(context)) }
    var notificationRequested by rememberSaveable { mutableStateOf(false) }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasNotificationPermission = granted
        if (granted) {
            MaskService.sendAction(context, MaskService.ACTION_ENSURE_RUNNING)
        }
    }

    // Re-read permissions after returning from system settings, and make sure
    // the foreground service (and therefore its controls) is alive whenever
    // notification permission is available.
    LaunchedEffect(resumeTick) {
        hasOverlayPermission = Settings.canDrawOverlays(context)
        hasNotificationPermission = hasNotificationPermission(context)
        if (hasNotificationPermission) {
            MaskService.sendAction(context, MaskService.ACTION_ENSURE_RUNNING)
        }
    }

    LaunchedEffect(Unit) {
        if (!hasNotificationPermission && !notificationRequested) {
            notificationRequested = true
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val requestNotification: () -> Unit = {
        if (!notificationRequested && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationRequested = true
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openNotificationSettings(context)
        }
    }

    val onToggleMask: () -> Unit = {
        when {
            maskVisible -> MaskService.sendAction(context, MaskService.ACTION_HIDE_MASK)
            !hasNotificationPermission -> requestNotification()
            !hasOverlayPermission && !accessibilityConnected -> openOverlaySettings(context)
            else -> MaskService.sendAction(context, MaskService.ACTION_SHOW_MASK)
        }
    }

    val onToggleAutomation: () -> Unit = {
        when {
            automationRunning ->
                MaskService.sendAction(context, MaskService.ACTION_PAUSE_AUTOMATION)
            !accessibilityConnected -> openAccessibilitySettings(context)
            else ->
                MaskService.sendAction(context, MaskService.ACTION_START_AUTOMATION)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(modifier = Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "屏幕遮罩",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = Ink,
                )
                Text(
                    text = "第二阶段 · 全屏遮罩与自动滑动",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedInk,
                )
            }

            MaskStatusCard(
                maskVisible = maskVisible,
                serviceRunning = serviceRunning,
                maskMode = maskMode,
                onToggle = onToggleMask,
            )

            AutomationControlCard(
                running = automationRunning,
                phase = automationPhase,
                nextRunInMs = automationNextRunInMs,
                lastResult = automationLastResult,
                accessibilityConnected = accessibilityConnected,
                maskVisible = maskVisible,
                maskMode = maskMode,
                onToggle = onToggleAutomation,
            )

            AutomationSettingsCard(
                settings = automationSettings,
                onSave = { AutomationSettingsStore.save(it) },
            )

            PermissionsCard(
                hasOverlayPermission = hasOverlayPermission,
                hasNotificationPermission = hasNotificationPermission,
                accessibilityConnected = accessibilityConnected,
                onOverlayClick = { openOverlaySettings(context) },
                onNotificationClick = requestNotification,
                onAccessibilityClick = { openAccessibilitySettings(context) },
            )

            ExperimentCard()

            if (serviceRunning) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TextButton(
                        onClick = {
                            MaskService.sendAction(context, MaskService.ACTION_STOP_SERVICE)
                        },
                    ) {
                        Text(text = "停止后台服务并移除通知", color = MutedInk)
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun MaskStatusCard(
    maskVisible: Boolean,
    serviceRunning: Boolean,
    maskMode: MaskMode,
    onToggle: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (maskVisible) Ink else Color.White,
        ),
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
                        .background(if (maskVisible) Color(0xFF5EEAD4) else Color(0xFF94A3B8)),
                )
                Text(
                    text = if (maskVisible) "遮罩已开启" else "遮罩已关闭",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (maskVisible) Color.White else Ink,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = if (maskVisible) {
                    "黑色区域会挡住触摸。双击可关闭；下拉通知栏或执行自动滑动时，遮罩会短暂让出，结束后自动恢复。"
                } else {
                    "开启后遮罩会延伸到状态栏、刘海和底部导航区。通知会一直保留，可随时再次开启。"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (maskVisible) Color(0xFFCBD5E1) else MutedInk,
                lineHeight = 21.sp,
            )

            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onToggle,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp),
                colors = if (maskVisible) {
                    ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Ink,
                    )
                } else {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = Color.White,
                    )
                },
                contentPadding = PaddingValues(horizontal = 20.dp),
            ) {
                Text(
                    text = if (maskVisible) "关闭遮罩" else "开启遮罩",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = when {
                    maskVisible && maskMode == MaskMode.NONE ->
                        "当前：遮罩暂时让出（通知栏或自动滑动）· 结束后自动恢复"
                    maskVisible && maskMode == MaskMode.ACCESSIBILITY_OVERLAY ->
                        "当前：无障碍全覆盖 · 状态栏与底部导航也由遮罩覆盖"
                    maskVisible && maskMode == MaskMode.STANDARD_OVERLAY ->
                        "当前：普通悬浮窗 · 系统状态栏图标与底部手势条仍在最上层"
                    serviceRunning -> "后台服务运行中 · 通知栏按钮已就绪"
                    else -> "后台服务未运行"
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (maskVisible) Color(0xFF94A3B8) else MutedInk,
                lineHeight = 18.sp,
            )
        }
    }
}

@Composable
private fun PermissionsCard(
    hasOverlayPermission: Boolean,
    hasNotificationPermission: Boolean,
    accessibilityConnected: Boolean,
    onOverlayClick: () -> Unit,
    onNotificationClick: () -> Unit,
    onAccessibilityClick: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = "授权与覆盖模式",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = Ink,
            )
            Spacer(modifier = Modifier.height(4.dp))

            PermissionRow(
                title = "显示在其他应用上层",
                description = "基础悬浮窗模式使用；开启下方无障碍服务后，会优先使用无障碍全覆盖。",
                granted = hasOverlayPermission,
                actionLabel = "去授权",
                onClick = onOverlayClick,
            )
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 14.dp),
                color = Color(0xFFE2E8F0),
            )
            PermissionRow(
                title = "通知权限",
                description = "用于常驻通知，以及通知里的遮罩和自动滑动控制按钮。",
                granted = hasNotificationPermission,
                actionLabel = "开启通知",
                onClick = onNotificationClick,
            )
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 14.dp),
                color = Color(0xFFE2E8F0),
            )
            PermissionRow(
                title = "无障碍服务（全覆盖）",
                description = "盖住状态栏图标、底部导航条和通知栏；下拉通知时遮罩自动让出。自动滑动也需要它来注入手势。",
                granted = accessibilityConnected,
                actionLabel = "去开启",
                onClick = onAccessibilityClick,
            )
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    description: String,
    granted: Boolean,
    actionLabel: String,
    onClick: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = Ink,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (granted) "已授权" else "未授权",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (granted) Teal else Color(0xFFB45309),
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MutedInk,
                lineHeight = 19.sp,
                modifier = Modifier.weight(1f),
            )
            if (!granted) {
                FilledTonalButton(
                    onClick = onClick,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(text = actionLabel, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun ExperimentCard() {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "自动滑动怎么工作",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                text = "到点时不会在遮罩上开孔，而是直接撤下整块遮罩，等待页面显示后执行一次“上滑 → 停顿 → 原路下滑”，手势结束后再恢复遮罩。遮罩开关和自动滑动互相独立：遮罩关着也会滑动；滑动途中如果你关了遮罩，结束后不会再把它打开。屏幕熄灭、锁屏或通知栏正开着时，该轮会跳过。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                lineHeight = 22.sp,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f))
            StepText("1", "确认无障碍服务已开启，按需要打开遮罩，然后在下面设置参数并点“保存参数”。")
            StepText("2", "点“开始自动滑动”，切到要操作的页面；默认先等 5 秒，再开始第一轮。")
            StepText("3", "倒计时结束时遮罩会短暂消失，先上滑、停顿、再下滑，随后自动恢复。")
            StepText("4", "主页面或通知栏都可以暂停自动滑动、关闭遮罩；这两个开关互不控制。")
        }
    }
}

@Composable
private fun StepText(number: String, text: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.8f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            lineHeight = 22.sp,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun hasNotificationPermission(context: Context): Boolean {
    return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
}

private fun openOverlaySettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${context.packageName}"),
    )
    context.startActivity(intent)
}

private fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }
    context.startActivity(intent)
}

private fun openAccessibilitySettings(context: Context) {
    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
}
