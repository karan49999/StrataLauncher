package com.karan.strata

import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.abs

/**
 * Home page container that detects:
 *  - swipe down (when the list is at the top)    -> notifications
 *  - swipe up   (when the list is at the bottom) -> search
 *  - long-press on empty space                   -> launcher settings
 * Horizontal swipes are left to the parent ViewPager2 (widget pages).
 */
class HomeGestureLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    var onSwipeDown: (() -> Unit)? = null
    var onSwipeUp: (() -> Unit)? = null
    var onLongPressEmpty: (() -> Unit)? = null
    var onDoubleTapEmpty: (() -> Unit)? = null
    var canScrollUp: () -> Boolean = { false }
    var canScrollDown: () -> Boolean = { false }

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var fired = false

    private val detector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true
        override fun onDoubleTap(e: MotionEvent): Boolean {
            onDoubleTapEmpty?.invoke()
            return true
        }
        override fun onLongPress(e: MotionEvent) {
            if (fired) return
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            onLongPressEmpty?.invoke()
        }
    })

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                fired = false
            }
            MotionEvent.ACTION_MOVE -> if (!fired && checkSwipe(ev)) return true
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        detector.onTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                fired = false
            }
            MotionEvent.ACTION_MOVE -> if (!fired) checkSwipe(ev)
        }
        return true
    }

    private fun checkSwipe(ev: MotionEvent): Boolean {
        val dx = ev.x - downX
        val dy = ev.y - downY
        if (abs(dy) < slop * 3 || abs(dy) < abs(dx) * 1.5f) return false
        if (dy > 0 && !canScrollUp()) {
            fired = true
            onSwipeDown?.invoke()
            return true
        }
        if (dy < 0 && !canScrollDown()) {
            fired = true
            onSwipeUp?.invoke()
            return true
        }
        return false
    }
}
