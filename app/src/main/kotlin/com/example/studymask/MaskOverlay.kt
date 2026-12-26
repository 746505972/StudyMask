package com.example.studymask

import android.content.Context
import android.graphics.PixelFormat
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager

/**
 * Owns the single system overlay used by the first experiment.
 *
 * TYPE_APPLICATION_OVERLAY sits above ordinary apps but below the system's
 * status bar and notification shade. That leaves the status-bar gesture
 * available for pulling down the shade while the rest of the display is ours.
 */
class MaskOverlay(
    private val context: Context,
    private val windowType: Int = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
) {

    private val windowManager = context.getSystemService(WindowManager::class.java)
    private var maskView: MaskView? = null

    val isShowing: Boolean
        get() = maskView != null

    fun show(onDoubleTap: () -> Unit): Boolean {
        if (maskView != null) return true
        if (windowType == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY &&
            !Settings.canDrawOverlays(context)
        ) {
            return false
        }

        val view = MaskView(context).apply {
            this.onDoubleTap = onDoubleTap
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            title = "StudyMaskOverlay"

            // Let the black window extend underneath the status bar, display
            // cutout and gesture-navigation area instead of stopping at the
            // activity's content insets.
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            fitInsetsTypes = 0

            @Suppress("DEPRECATION")
            systemUiVisibility =
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }

        return try {
            windowManager.addView(view, params)
            maskView = view
            true
        } catch (error: Exception) {
            // Permission can be revoked between the check and addView, and
            // some OEM builds can reject a particular overlay configuration.
            Log.e(TAG, "Unable to add overlay of type $windowType", error)
            false
        }
    }

    fun hide() {
        val view = maskView ?: return
        maskView = null
        try {
            windowManager.removeViewImmediate(view)
        } catch (_: IllegalArgumentException) {
            // Already detached, for example if the window manager cleaned it up.
        }
    }

    companion object {
        private const val TAG = "StudyMaskOverlay"
    }
}
