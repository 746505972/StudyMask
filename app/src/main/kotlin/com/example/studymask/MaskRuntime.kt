package com.example.studymask

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Process-wide state shared by the service and the Compose UI.
 *
 * The foreground service writes the mask/automation fields and the
 * AccessibilityService writes accessibilityConnected. Everything lives in the
 * same process, so a small observable state object keeps the UI in sync
 * without needing a binder.
 */
object MaskRuntime {
    /** User intent: whether the mask should be on. Temporarily yielding does not clear this. */
    val maskVisible = MutableStateFlow(false)
    val serviceRunning = MutableStateFlow(false)
    val accessibilityConnected = MutableStateFlow(false)
    /** What is physically on screen right now; NONE while yielding to system UI or a swipe. */
    val maskMode = MutableStateFlow(MaskMode.NONE)
    val automationRunning = MutableStateFlow(false)
    val automationPhase = MutableStateFlow(AutomationPhase.STOPPED)
    val automationNextRunInMs = MutableStateFlow<Long?>(null)
    val automationLastResult = MutableStateFlow("尚未运行")
}

enum class MaskMode {
    NONE,
    STANDARD_OVERLAY,
    ACCESSIBILITY_OVERLAY,
}

enum class AutomationPhase {
    STOPPED,
    WAITING,
    SWIPING,
}
