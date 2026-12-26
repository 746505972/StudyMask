package com.example.studymask

import android.content.Context
import android.graphics.Color
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View

/**
 * An opaque, touch-consuming view. A single tap does nothing; a double tap
 * asks the service to remove the mask.
 *
 * This is a plain Android View rather than Compose because it is the only
 * content of a system overlay window and does not need a recomposition tree.
 */
class MaskView(context: Context) : View(context) {

    var onDoubleTap: (() -> Unit)? = null

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onDoubleTap(e: MotionEvent): Boolean {
                post { onDoubleTap?.invoke() }
                return true
            }
        },
    )

    init {
        setBackgroundColor(Color.BLACK)
        isClickable = true
        contentDescription = "全屏遮罩，双击关闭"
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            performClick()
        }
        gestureDetector.onTouchEvent(event)
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}

