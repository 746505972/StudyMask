package com.example.studymask

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.view.WindowManager
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Full-coverage overlay owner and gesture executor.
 *
 * TYPE_ACCESSIBILITY_OVERLAY is allowed above the status bar and navigation
 * bar on Android. The foreground service still owns the visible state and the
 * notification; this service supplies the stronger window type and performs
 * the up-then-down touch gesture only when the foreground service asks for it.
 */
class MaskAccessibilityService : AccessibilityService() {

    private var overlay: MaskOverlay? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var watchingShade = false
    private var shadeInactivePolls = 0

    private val shadePoll = object : Runnable {
        override fun run() {
            if (!watchingShade) return
            if (isSystemWindowActive()) {
                shadeInactivePolls = 0
                mainHandler.postDelayed(this, SHADE_POLL_MS)
            } else {
                shadeInactivePolls += 1
                // Require a few quiet checks so a transient focus change during
                // the shade animation does not restore the mask over the shade.
                if (shadeInactivePolls >= SHADE_INACTIVE_POLLS) {
                    watchingShade = false
                    onShadeClosed?.invoke()
                } else {
                    mainHandler.postDelayed(this, SHADE_POLL_MS)
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i(TAG, "onServiceConnected")
        instance = this
        MaskRuntime.accessibilityConnected.value = true
    }

    fun showMask(onDoubleTap: () -> Unit): Boolean {
        if (overlay?.isShowing == true) return true

        val candidate = MaskOverlay(
            context = this,
            windowType = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        )
        if (!candidate.show(onDoubleTap)) return false

        overlay = candidate
        return true
    }

    fun hideMask() {
        overlay?.hide()
        overlay = null
    }

    val isOverlayShowing: Boolean
        get() = overlay?.isShowing == true

    fun isNotificationShadeOpen(): Boolean = isSystemWindowActive()

    /**
     * Inject one up-then-down touch sequence at the configured screen-relative
     * position. The mask owner must already have removed the overlay so the
     * events land on the app underneath instead of on our black view.
     */
    suspend fun performSwipeSequence(settings: AutomationSettings): Boolean {
        val safe = settings.normalized()
        val metrics = resources.displayMetrics
        val geometry = safe.swipeGeometry(metrics.widthPixels.toFloat(), metrics.heightPixels.toFloat())
        val upPath = Path().apply {
            moveTo(geometry.x, geometry.lowerY)
            lineTo(geometry.x, geometry.upperY)
        }
        val downPath = Path().apply {
            moveTo(geometry.x, geometry.upperY)
            lineTo(geometry.x, geometry.lowerY)
        }

        val duration = safe.swipeDurationMs.toLong()
        val gap = safe.pauseBetweenSwipesMs.toLong()
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(upPath, 0L, duration))
            .addStroke(
                GestureDescription.StrokeDescription(downPath, duration + gap, duration),
            )
            .build()

        Log.i(
            TAG,
            "gesture plan: display=${metrics.widthPixels}x${metrics.heightPixels} " +
                "x=${geometry.x} upperY=${geometry.upperY} lowerY=${geometry.lowerY} " +
                "duration=$duration gap=$gap",
        )

        val totalMs = duration * 2 + gap
        return withTimeoutOrNull(totalMs + 1_500L) {
            suspendCancellableCoroutine { continuation ->
                val callback = object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        Log.i(TAG, "gesture completed")
                        if (continuation.isActive) continuation.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        Log.w(TAG, "gesture cancelled by the system")
                        if (continuation.isActive) continuation.resume(false)
                    }
                }
                val accepted = dispatchGesture(gesture, callback, mainHandler)
                Log.i(TAG, "dispatchGesture accepted=$accepted")
                if (!accepted && continuation.isActive) {
                    continuation.resume(false)
                }
            }
        } ?: run {
            Log.w(TAG, "gesture timed out after ${totalMs + 1_500L} ms")
            false
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val current = event ?: return
        if (watchingShade ||
            current.packageName != SYSTEM_UI_PACKAGE ||
            current.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        ) {
            return
        }

        // On Android 16, expanding the notification shade makes its own
        // TYPE_SYSTEM window active/focused. A touchable accessibility overlay
        // is drawn above that shade, so the mask has to yield while the user
        // is interacting with system UI.
        if (isSystemWindowActive(current.windowId)) {
            Log.i(TAG, "notification shade opened; pausing mask overlay")
            watchingShade = true
            shadeInactivePolls = 0
            onShadeOpened?.invoke()
            mainHandler.removeCallbacks(shadePoll)
            mainHandler.postDelayed(shadePoll, SHADE_POLL_MS)
        }
    }

    private fun isSystemWindowActive(requiredWindowId: Int = -1): Boolean {
        return try {
            windows.any { window ->
                window.type == AccessibilityWindowInfo.TYPE_SYSTEM &&
                    window.isActive &&
                    window.isFocused &&
                    (requiredWindowId == -1 || window.id == requiredWindowId)
            }
        } catch (_: Exception) {
            false
        }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        Log.i(TAG, "onUnbind")
        teardown()
        onDisconnected?.invoke()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        Log.i(TAG, "onDestroy")
        teardown()
        super.onDestroy()
    }

    private fun teardown() {
        hideMask()
        watchingShade = false
        mainHandler.removeCallbacks(shadePoll)
        if (instance === this) instance = null
        MaskRuntime.accessibilityConnected.value = false
    }

    companion object {
        private const val TAG = "StudyMaskA11y"
        private const val SYSTEM_UI_PACKAGE = "com.android.systemui"
        private const val SHADE_POLL_MS = 200L
        private const val SHADE_INACTIVE_POLLS = 3

        @Volatile
        var instance: MaskAccessibilityService? = null
            private set

        /** Set by MaskService so an overlay removed by the system clears its notification. */
        @Volatile
        var onDisconnected: (() -> Unit)? = null

        /** Called when the notification shade opens above the accessibility overlay. */
        @Volatile
        var onShadeOpened: (() -> Unit)? = null

        /** Called after the notification shade has collapsed again. */
        @Volatile
        var onShadeClosed: (() -> Unit)? = null
    }
}
