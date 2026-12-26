package com.example.studymask

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * One foreground service owns both features:
 *
 *  - mask:     user-controlled black overlay, with temporary yielding for the
 *              notification shade and for automatic swipes;
 *  - auto:     independent periodic up-then-down gesture cycle.
 *
 * "Mask on" and "auto running" are deliberately separate user intents. If the
 * mask is on when a swipe fires, the physical overlay is removed for the
 * gesture and put back afterwards. Turning the mask off during that moment is
 * remembered, so the gesture completion will not turn it back on.
 */
class MaskService : Service() {

    private var standardOverlay: MaskOverlay? = null
    private val holdReasons = mutableSetOf<HoldReason>()
    private val automationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var automationJob: Job? = null
    private var pauseRequested = false

    private val onAccessibilityLost: () -> Unit = { onAccessibilityDisconnected() }
    private val onShadeOpened: () -> Unit = {
        if (MaskRuntime.maskMode.value != MaskMode.STANDARD_OVERLAY) {
            addHold(HoldReason.NOTIFICATION_SHADE, "notification shade")
        }
    }
    private val onShadeClosed: () -> Unit = {
        removeHold(HoldReason.NOTIFICATION_SHADE)
    }

    override fun onCreate() {
        super.onCreate()
        AutomationSettingsStore.init(applicationContext)

        MaskRuntime.maskVisible.value = false
        MaskRuntime.maskMode.value = MaskMode.NONE
        MaskRuntime.serviceRunning.value = true
        MaskRuntime.automationRunning.value = false
        MaskRuntime.automationPhase.value = AutomationPhase.STOPPED
        MaskRuntime.automationNextRunInMs.value = null
        MaskRuntime.automationLastResult.value = "尚未运行"
        holdReasons.clear()

        MaskAccessibilityService.onDisconnected = onAccessibilityLost
        MaskAccessibilityService.onShadeOpened = onShadeOpened
        MaskAccessibilityService.onShadeClosed = onShadeClosed

        createNotificationChannel()
        startForeground(
            NOTIFICATION_ID,
            buildNotification(maskVisible = false, automationRunning = false),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            },
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SHOW_MASK -> showMask()
            ACTION_HIDE_MASK -> hideMask()
            ACTION_TOGGLE_MASK -> if (MaskRuntime.maskVisible.value) hideMask() else showMask()
            ACTION_START_AUTOMATION -> startAutomation()
            ACTION_PAUSE_AUTOMATION -> pauseAutomation()
            ACTION_TOGGLE_AUTOMATION -> {
                if (MaskRuntime.automationRunning.value) pauseAutomation() else startAutomation()
            }
            ACTION_STOP_SERVICE -> stopMaskService()
            // ACTION_ENSURE_RUNNING and a null restart intent only need the
            // foreground notification that onCreate has already posted.
        }
        return START_STICKY
    }

    // ---------------------------------------------------------------------
    // Mask visibility and temporary holds
    // ---------------------------------------------------------------------

    /** User asked for the mask to be on. */
    private fun showMask() {
        if (MaskRuntime.maskVisible.value) {
            updateNotification()
            return
        }

        MaskRuntime.maskVisible.value = true
        val accessibilityService = MaskAccessibilityService.instance
        if (accessibilityService?.isNotificationShadeOpen() == true) {
            // Pressed "开启遮罩" from the notification while the shade was
            // still open. Keep the logical mask on, but let the shade remain
            // visible until it is collapsed.
            addHold(HoldReason.NOTIFICATION_SHADE, "notification shade already open")
            updateNotification()
            Log.i(TAG, "showMask deferred: notification shade is already open")
            return
        }

        ensureOverlayShown()
        updateNotification()
    }

    /** Put the physical overlay on screen if user intent and no hold forbid it. */
    private fun ensureOverlayShown() {
        if (!MaskRuntime.maskVisible.value ||
            holdReasons.isNotEmpty() ||
            MaskRuntime.maskMode.value != MaskMode.NONE
        ) {
            return
        }

        // Prefer the accessibility overlay: it can cover system bars and the
        // shade itself. Fall back to the ordinary overlay while the
        // accessibility service is not enabled.
        var mode = MaskMode.NONE
        var shown = MaskAccessibilityService.instance?.showMask(onDoubleTap = ::hideMask) == true
        if (shown) {
            mode = MaskMode.ACCESSIBILITY_OVERLAY
        } else {
            val fallback = standardOverlay ?: MaskOverlay(this).also { standardOverlay = it }
            shown = fallback.show(onDoubleTap = ::hideMask)
            if (shown) mode = MaskMode.STANDARD_OVERLAY
        }

        if (shown) {
            MaskRuntime.maskMode.value = mode
            Log.i(TAG, "mask shown mode=$mode")
        } else {
            MaskRuntime.maskMode.value = MaskMode.NONE
            MaskRuntime.maskVisible.value = false
            Toast.makeText(
                applicationContext,
                "无法显示遮罩，请开启“显示在其他应用上层”或无障碍服务",
                Toast.LENGTH_LONG,
            ).show()
            Log.w(TAG, "mask could not be shown")
        }
    }

    /** Remove the physical overlay without changing the user's logical intent. */
    private fun hidePhysicalOverlay() {
        MaskAccessibilityService.instance?.hideMask()
        standardOverlay?.hide()
        MaskRuntime.maskMode.value = MaskMode.NONE
    }

    /** User asked for the mask to be off. Holds may remain for the running gesture/shade. */
    private fun hideMask() {
        MaskRuntime.maskVisible.value = false
        hidePhysicalOverlay()
        Log.i(TAG, "mask hidden by user intent")
        updateNotification()
    }

    /**
     * Temporarily remove the overlay for a system UI surface or an automatic
     * gesture. Multiple holds are reference-counted as a set: for example a
     * gesture can finish while the shade is still open, and the mask must wait
     * for the shade hold to be removed too.
     */
    private fun addHold(reason: HoldReason, description: String) {
        if (!holdReasons.add(reason)) return
        Log.i(TAG, "hold added: $reason ($description)")
        if (MaskRuntime.maskVisible.value && MaskRuntime.maskMode.value != MaskMode.NONE) {
            hidePhysicalOverlay()
            Log.i(TAG, "mask yielded for $reason")
        }
    }

    private fun removeHold(reason: HoldReason) {
        if (!holdReasons.remove(reason)) return
        Log.i(TAG, "hold removed: $reason")
        if (MaskRuntime.maskVisible.value && holdReasons.isEmpty()) {
            ensureOverlayShown()
            Log.i(TAG, "mask restored after $reason")
            updateNotification()
        }
    }

    private fun onAccessibilityDisconnected() {
        val automationWasRunning = MaskRuntime.automationRunning.value
        pauseAutomation(force = true)
        holdReasons.clear()

        if (MaskRuntime.maskMode.value != MaskMode.STANDARD_OVERLAY) {
            MaskRuntime.maskVisible.value = false
            MaskRuntime.maskMode.value = MaskMode.NONE
            MaskRuntime.automationNextRunInMs.value = null
        }
        if (automationWasRunning) {
            MaskRuntime.automationLastResult.value = "无障碍服务已断开，自动滑动已停止"
        }
        updateNotification()
        Log.i(TAG, "accessibility disconnected; mask/auto state reconciled")
    }

    // ---------------------------------------------------------------------
    // Automatic swipe scheduler
    // ---------------------------------------------------------------------

    private fun startAutomation() {
        if (MaskRuntime.automationRunning.value || automationJob?.isActive == true) return
        if (MaskAccessibilityService.instance == null) {
            MaskRuntime.automationLastResult.value = "无法开始：请先开启无障碍服务"
            Toast.makeText(applicationContext, "自动滑动需要无障碍服务", Toast.LENGTH_LONG).show()
            updateNotification()
            return
        }

        // The settings themselves are never modified by starting/stopping.
        val initialDelayMs =
            AutomationSettingsStore.settings.value.normalized().initialDelaySeconds * 1_000L
        pauseRequested = false
        MaskRuntime.automationRunning.value = true
        MaskRuntime.automationPhase.value = AutomationPhase.WAITING
        MaskRuntime.automationNextRunInMs.value = initialDelayMs
        MaskRuntime.automationLastResult.value = "尚未执行"
        updateNotification()
        Log.i(TAG, "automation started; first delay=${initialDelayMs}ms")

        automationJob = automationScope.launch {
            runAutomationLoop(initialDelayMs)
        }
    }

    private fun pauseAutomation(force: Boolean = false) {
        if (!MaskRuntime.automationRunning.value && automationJob == null) return
        pauseRequested = true

        // Do not cut a gesture off midway for a normal pause: let it finish,
        // restore the overlay, and then stop before scheduling another cycle.
        if (!force && MaskRuntime.automationPhase.value == AutomationPhase.SWIPING) {
            MaskRuntime.automationLastResult.value = "正在完成本次滑动，完成后暂停"
            Log.i(TAG, "automation pause requested; finishing current gesture")
            return
        }

        automationJob?.cancel()
        Log.i(TAG, "automation pause requested; force=$force")
        if (force) {
            automationJob = null
            MaskRuntime.automationRunning.value = false
            MaskRuntime.automationPhase.value = AutomationPhase.STOPPED
            MaskRuntime.automationNextRunInMs.value = null
            updateNotification()
        }
    }

    private suspend fun runAutomationLoop(initialDelayMs: Long) {
        try {
            var waitMs = initialDelayMs
            while (!pauseRequested && MaskRuntime.automationRunning.value) {
                MaskRuntime.automationPhase.value = AutomationPhase.WAITING
                waitWithCountdown(waitMs)

                if (pauseRequested || !MaskRuntime.automationRunning.value) break

                val settings = AutomationSettingsStore.settings.value.normalized()
                MaskRuntime.automationPhase.value = AutomationPhase.SWIPING
                MaskRuntime.automationNextRunInMs.value = null
                val result = performAutomationCycle(settings)
                MaskRuntime.automationLastResult.value = result
                Log.i(TAG, "automation cycle finished: $result")

                if (pauseRequested || !MaskRuntime.automationRunning.value) break
                waitMs = settings.intervalSeconds * 1_000L
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            MaskRuntime.automationLastResult.value =
                "自动滑动异常：${error.message ?: error.javaClass.simpleName}"
            Log.e(TAG, "automation loop failed", error)
        } finally {
            MaskRuntime.automationRunning.value = false
            MaskRuntime.automationPhase.value = AutomationPhase.STOPPED
            MaskRuntime.automationNextRunInMs.value = null
            pauseRequested = false
            automationJob = null
            updateNotification()
            Log.i(TAG, "automation loop stopped")
        }
    }

    private suspend fun waitWithCountdown(durationMs: Long) {
        val endAt = SystemClock.elapsedRealtime() + durationMs
        while (true) {
            val remaining = endAt - SystemClock.elapsedRealtime()
            if (remaining <= 0L) break
            MaskRuntime.automationNextRunInMs.value = remaining
            // More frequent than the visible once-per-second tick, so the UI
            // does not appear to skip a second.
            delay(minOf(remaining, 200L))
        }
        MaskRuntime.automationNextRunInMs.value = 0L
    }

    private suspend fun performAutomationCycle(settings: AutomationSettings): String {
        if (!isDeviceReady()) return "已跳过：屏幕未点亮或未解锁"

        val accessibility = MaskAccessibilityService.instance
            ?: return "已跳过：无障碍服务未连接"
        if (accessibility.isNotificationShadeOpen()) {
            return "已跳过：通知栏正打开"
        }

        addHold(HoldReason.AUTOMATION_GESTURE, "automatic swipe")
        try {
            if (settings.settleDelayMs > 0) {
                delay(settings.settleDelayMs.toLong())
            }

            if (!isDeviceReady()) return "已跳过：屏幕已熄灭或锁定"
            val gestureService = MaskAccessibilityService.instance
                ?: return "已跳过：无障碍服务已断开"
            if (gestureService.isNotificationShadeOpen()) {
                return "已跳过：通知栏已打开"
            }

            val completed = gestureService.performSwipeSequence(settings)
            return if (completed) "成功：已上滑并下滑" else "失败：系统未完成手势"
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Log.e(TAG, "automatic gesture failed", error)
            return "失败：${error.message ?: error.javaClass.simpleName}"
        } finally {
            // If the user turned the mask off during the swipe, this removes
            // the hold but does not re-show the mask. If it is still on, this
            // restores the full-screen mask now (unless the shade is also open).
            removeHold(HoldReason.AUTOMATION_GESTURE)
        }
    }

    private fun isDeviceReady(): Boolean {
        val powerManager = getSystemService(PowerManager::class.java)
        val keyguardManager = getSystemService(KeyguardManager::class.java)
        return powerManager.isInteractive && !keyguardManager.isKeyguardLocked
    }

    private fun stopMaskService() {
        pauseAutomation(force = true)
        holdReasons.clear()
        MaskRuntime.maskVisible.value = false
        hidePhysicalOverlay()
        MaskRuntime.automationRunning.value = false
        MaskRuntime.automationPhase.value = AutomationPhase.STOPPED
        MaskRuntime.automationNextRunInMs.value = null
        MaskRuntime.maskMode.value = MaskMode.NONE
        MaskRuntime.serviceRunning.value = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // ---------------------------------------------------------------------
    // Notification
    // ---------------------------------------------------------------------

    private fun updateNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        try {
            NotificationManagerCompat.from(this).notify(
                NOTIFICATION_ID,
                buildNotification(
                    maskVisible = MaskRuntime.maskVisible.value,
                    automationRunning = MaskRuntime.automationRunning.value,
                ),
            )
        } catch (_: SecurityException) {
            // Notification permission can be revoked while the service runs.
            // The foreground service and mask remain usable; the in-app
            // controls and double tap are still available.
        }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notification_channel_description)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(
        maskVisible: Boolean,
        automationRunning: Boolean,
    ): Notification {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        val contentIntent = PendingIntent.getActivity(
            this,
            REQUEST_CONTENT,
            Intent(this, MainActivity::class.java).apply {
                this.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            flags,
        )

        val toggleIntent = Intent(this, MaskService::class.java).apply {
            action = if (maskVisible) ACTION_HIDE_MASK else ACTION_SHOW_MASK
        }
        val togglePendingIntent = PendingIntent.getService(
            this,
            if (maskVisible) REQUEST_HIDE else REQUEST_SHOW,
            toggleIntent,
            flags,
        )

        val automationIntent = Intent(this, MaskService::class.java).apply {
            action = if (automationRunning) ACTION_PAUSE_AUTOMATION else ACTION_START_AUTOMATION
        }
        val automationPendingIntent = PendingIntent.getService(
            this,
            if (automationRunning) REQUEST_PAUSE_AUTOMATION else REQUEST_START_AUTOMATION,
            automationIntent,
            flags,
        )

        val stopPendingIntent = PendingIntent.getService(
            this,
            REQUEST_STOP,
            Intent(this, MaskService::class.java).setAction(ACTION_STOP_SERVICE),
            flags,
        )

        val textRes = when {
            maskVisible && automationRunning -> R.string.notification_text_on_auto
            maskVisible -> R.string.notification_text_on_idle
            automationRunning -> R.string.notification_text_off_auto
            else -> R.string.notification_text_off_idle
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_mask)
            .setContentTitle(
                getString(
                    if (maskVisible) R.string.notification_title_on
                    else R.string.notification_title_off,
                ),
            )
            .setContentText(getString(textRes))
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(
                0,
                getString(
                    if (maskVisible) R.string.action_hide_mask else R.string.action_show_mask,
                ),
                togglePendingIntent,
            )
            .addAction(
                0,
                getString(
                    if (automationRunning) R.string.action_pause_automation
                    else R.string.action_start_automation,
                ),
                automationPendingIntent,
            )
            .addAction(0, getString(R.string.action_stop_service), stopPendingIntent)
            .build()
    }

    override fun onDestroy() {
        pauseAutomation(force = true)
        automationScope.cancel()
        holdReasons.clear()
        MaskAccessibilityService.instance?.hideMask()
        standardOverlay?.hide()
        MaskRuntime.maskVisible.value = false
        MaskRuntime.maskMode.value = MaskMode.NONE
        MaskRuntime.serviceRunning.value = false
        MaskRuntime.automationRunning.value = false
        MaskRuntime.automationPhase.value = AutomationPhase.STOPPED
        MaskRuntime.automationNextRunInMs.value = null

        if (MaskAccessibilityService.onDisconnected === onAccessibilityLost) {
            MaskAccessibilityService.onDisconnected = null
        }
        if (MaskAccessibilityService.onShadeOpened === onShadeOpened) {
            MaskAccessibilityService.onShadeOpened = null
        }
        if (MaskAccessibilityService.onShadeClosed === onShadeClosed) {
            MaskAccessibilityService.onShadeClosed = null
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private enum class HoldReason {
        NOTIFICATION_SHADE,
        AUTOMATION_GESTURE,
    }

    companion object {
        const val ACTION_ENSURE_RUNNING = "com.example.studymask.action.ENSURE_RUNNING"
        const val ACTION_SHOW_MASK = "com.example.studymask.action.SHOW_MASK"
        const val ACTION_HIDE_MASK = "com.example.studymask.action.HIDE_MASK"
        const val ACTION_TOGGLE_MASK = "com.example.studymask.action.TOGGLE_MASK"
        const val ACTION_START_AUTOMATION = "com.example.studymask.action.START_AUTOMATION"
        const val ACTION_PAUSE_AUTOMATION = "com.example.studymask.action.PAUSE_AUTOMATION"
        const val ACTION_TOGGLE_AUTOMATION = "com.example.studymask.action.TOGGLE_AUTOMATION"
        const val ACTION_STOP_SERVICE = "com.example.studymask.action.STOP_SERVICE"

        private const val CHANNEL_ID = "mask_controls"
        private const val NOTIFICATION_ID = 1001
        private const val REQUEST_CONTENT = 10
        private const val REQUEST_SHOW = 11
        private const val REQUEST_HIDE = 12
        private const val REQUEST_STOP = 13
        private const val REQUEST_START_AUTOMATION = 14
        private const val REQUEST_PAUSE_AUTOMATION = 15
        private const val TAG = "StudyMaskService"

        fun sendAction(context: Context, action: String) {
            val intent = Intent(context, MaskService::class.java).setAction(action)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
