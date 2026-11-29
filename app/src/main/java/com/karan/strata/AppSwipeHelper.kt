package com.karan.strata

import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs

/**
 * Gestures on the home list:
 *  - swipe RIGHT on an app → that app's widgets
 *  - swipe LEFT on an app  → right widget page
 *  - pull down at the top / up at the bottom → notifications / search
 * Swipes that start outside an app row are left to the page swiper.
 */
class AppSwipeHelper(
    private val isSwipeable: (Int) -> Boolean,
    private val onSwipeRight: (Int) -> Unit,
    private val onSwipeLeft: (Int) -> Unit,
    private val onPullDown: () -> Unit,
    private val onPullUp: () -> Unit,
    /** True for rows that handle their own taps (apps, folders, contacts). */
    private val isInteractive: (Int) -> Boolean = isSwipeable,
    private val onTapEmpty: (MotionEvent) -> Unit = {},
    private val onDoubleTapEmpty: () -> Unit = {},
    private val onLongPressEmpty: () -> Unit = {},
) : RecyclerView.OnItemTouchListener {

    private var detector: GestureDetector? = null
    private var downOnEmpty = false

    private fun detector(rv: RecyclerView): GestureDetector = detector ?: GestureDetector(
        rv.context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (downOnEmpty) onTapEmpty(e)
                return downOnEmpty
            }
            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (downOnEmpty) onDoubleTapEmpty()
                return downOnEmpty
            }
            override fun onLongPress(e: MotionEvent) {
                if (downOnEmpty && !decided) {
                    rv.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    onLongPressEmpty()
                }
            }
        },
    ).also { detector = it }

    private var slop = 0
    private var downX = 0f
    private var downY = 0f
    private var position = RecyclerView.NO_POSITION
    private var decided = false
    private var consuming = false

    override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
        if (slop == 0) slop = ViewConfiguration.get(rv.context).scaledTouchSlop
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            val child = rv.findChildViewUnder(e.x, e.y)
            val p = child?.let { rv.getChildAdapterPosition(it) } ?: RecyclerView.NO_POSITION
            downOnEmpty = p == RecyclerView.NO_POSITION || !isInteractive(p)
        }
        detector(rv).onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                decided = false
                consuming = false
                val child = rv.findChildViewUnder(e.x, e.y)
                position = child?.let { rv.getChildAdapterPosition(it) } ?: RecyclerView.NO_POSITION
                if (position != RecyclerView.NO_POSITION && isSwipeable(position)) {
                    // Keep the page swiper from stealing a horizontal swipe on an app.
                    rv.parent?.requestDisallowInterceptTouchEvent(true)
                } else {
                    position = RecyclerView.NO_POSITION
                }
            }
            MotionEvent.ACTION_MOVE -> if (!decided) {
                val dx = e.x - downX
                val dy = e.y - downY
                if (abs(dy) > slop && abs(dy) > abs(dx)) {
                    decided = true
                    if (dy > 0 && !rv.canScrollVertically(-1)) {
                        consuming = true
                        onPullDown()
                        return true
                    }
                    if (dy < 0 && !rv.canScrollVertically(1)) {
                        consuming = true
                        onPullUp()
                        return true
                    }
                    rv.parent?.requestDisallowInterceptTouchEvent(false)
                } else if (position != RecyclerView.NO_POSITION && abs(dx) > slop * 2 && abs(dx) > abs(dy) * 1.5f) {
                    decided = true
                    consuming = true
                    val p = position
                    if (dx > 0) onSwipeRight(p) else onSwipeLeft(p)
                    return true
                }
            }
        }
        return consuming
    }

    override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {
        detector(rv).onTouchEvent(e)
        if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) {
            consuming = false
        }
    }

    override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {}
}
