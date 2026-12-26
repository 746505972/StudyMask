package com.example.studymask

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * User-adjustable parameters for one automatic swipe cycle.
 *
 * One cycle is always: swipe up from the lower half to the upper half, wait,
 * then swipe down over the same path. The path is expressed relative to the
 * current display size so it survives density and resolution changes.
 */
data class AutomationSettings(
    val intervalSeconds: Int = 20,
    val initialDelaySeconds: Int = 5,
    val centerXPercent: Int = 50,
    val centerYPercent: Int = 58,
    val distancePercent: Int = 24,
    val swipeDurationMs: Int = 320,
    val pauseBetweenSwipesMs: Int = 500,
    val settleDelayMs: Int = 180,
) {
    /** Keep values safe for GestureDescription and inside the usable display. */
    fun normalized(): AutomationSettings {
        val safeInterval = intervalSeconds.coerceIn(1, 3_600)
        val safeInitialDelay = initialDelaySeconds.coerceIn(0, 600)
        val safeCenterX = centerXPercent.coerceIn(10, 90)
        val safeCenterY = centerYPercent.coerceIn(20, 80)
        val maxDistance = minOf(
            60,
            2 * (safeCenterY - 5),
            2 * (95 - safeCenterY),
        ).coerceAtLeast(4)
        return copy(
            intervalSeconds = safeInterval,
            initialDelaySeconds = safeInitialDelay,
            centerXPercent = safeCenterX,
            centerYPercent = safeCenterY,
            distancePercent = distancePercent.coerceIn(4, maxDistance),
            swipeDurationMs = swipeDurationMs.coerceIn(100, 2_000),
            pauseBetweenSwipesMs = pauseBetweenSwipesMs.coerceIn(0, 5_000),
            settleDelayMs = settleDelayMs.coerceIn(0, 2_000),
        )
    }

    /**
     * Pixel positions for the up-then-down path.
     *
     * The upward stroke travels from [SwipeGeometry.lowerY] to
     * [SwipeGeometry.upperY]; the return stroke travels back down.
     */
    fun swipeGeometry(width: Float, height: Float): SwipeGeometry {
        val safe = normalized()
        val halfDistance = height * safe.distancePercent / 200f
        val centerY = height * safe.centerYPercent / 100f
        return SwipeGeometry(
            x = width * safe.centerXPercent / 100f,
            upperY = centerY - halfDistance,
            lowerY = centerY + halfDistance,
        )
    }
}

data class SwipeGeometry(
    val x: Float,
    val upperY: Float,
    val lowerY: Float,
)

/**
 * Small synchronous settings store. A single process owns both the service
 * and the Compose UI, so a StateFlow in front of SharedPreferences is enough
 * and keeps edits immediately visible to the next swipe cycle.
 */
object AutomationSettingsStore {
    private const val PREFS_NAME = "automation_settings"
    private const val KEY_INTERVAL = "interval_seconds"
    private const val KEY_INITIAL_DELAY = "initial_delay_seconds"
    private const val KEY_CENTER_X = "center_x_percent"
    private const val KEY_CENTER_Y = "center_y_percent"
    private const val KEY_DISTANCE = "distance_percent"
    private const val KEY_DURATION = "swipe_duration_ms"
    private const val KEY_PAUSE = "pause_between_swipes_ms"
    private const val KEY_SETTLE = "settle_delay_ms"

    private lateinit var prefs: SharedPreferences
    private val _settings = MutableStateFlow(AutomationSettings())
    val settings: StateFlow<AutomationSettings> = _settings.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _settings.value = load()
    }

    fun save(value: AutomationSettings) {
        check(::prefs.isInitialized) { "AutomationSettingsStore.init must be called first" }
        val safe = value.normalized()
        _settings.value = safe
        prefs.edit()
            .putInt(KEY_INTERVAL, safe.intervalSeconds)
            .putInt(KEY_INITIAL_DELAY, safe.initialDelaySeconds)
            .putInt(KEY_CENTER_X, safe.centerXPercent)
            .putInt(KEY_CENTER_Y, safe.centerYPercent)
            .putInt(KEY_DISTANCE, safe.distancePercent)
            .putInt(KEY_DURATION, safe.swipeDurationMs)
            .putInt(KEY_PAUSE, safe.pauseBetweenSwipesMs)
            .putInt(KEY_SETTLE, safe.settleDelayMs)
            .apply()
    }

    private fun load(): AutomationSettings {
        val defaults = AutomationSettings()
        return AutomationSettings(
            intervalSeconds = prefs.getInt(KEY_INTERVAL, defaults.intervalSeconds),
            initialDelaySeconds = prefs.getInt(KEY_INITIAL_DELAY, defaults.initialDelaySeconds),
            centerXPercent = prefs.getInt(KEY_CENTER_X, defaults.centerXPercent),
            centerYPercent = prefs.getInt(KEY_CENTER_Y, defaults.centerYPercent),
            distancePercent = prefs.getInt(KEY_DISTANCE, defaults.distancePercent),
            swipeDurationMs = prefs.getInt(KEY_DURATION, defaults.swipeDurationMs),
            pauseBetweenSwipesMs = prefs.getInt(KEY_PAUSE, defaults.pauseBetweenSwipesMs),
            settleDelayMs = prefs.getInt(KEY_SETTLE, defaults.settleDelayMs),
        ).normalized()
    }
}

