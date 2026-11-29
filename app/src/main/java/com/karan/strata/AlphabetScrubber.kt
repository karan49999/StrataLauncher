package com.karan.strata

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.exp

/**
 * The vertical A–Z strip on the right edge. While your finger slides along it, the letters
 * near the finger bulge out to the left in a smooth wave and the app list jumps to that letter.
 *
 * Only the right-most [touchZone] accepts touches; the rest of the view's width is spare room
 * for the wave so it isn't clipped.
 */
class AlphabetScrubber @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val letters: List<Char> = listOf('#') + ('A'..'Z').toList()

    var available: Set<Char> = letters.toSet()
        set(value) {
            field = value
            invalidate()
        }

    var onLetter: ((Char) -> Unit)? = null
    var onScrubEnd: (() -> Unit)? = null
    var onDoubleTap: (() -> Unit)? = null

    var textColor: Int = Color.WHITE
        set(value) {
            field = value
            invalidate()
        }
    var accent: Int = Prefs.DEFAULT_ACCENT
        set(value) {
            field = value
            invalidate()
        }
    var shadowColor: Int = 0x80000000.toInt()
        set(value) {
            field = value
            paint.setShadowLayer(4f, 0f, 1f, value)
            invalidate()
        }

    private var downTime = 0L
    private var downY = 0f
    private var maxMove = 0f
    private var lastTapTime = 0L
    private var lastTapY = 0f

    private val density = resources.displayMetrics.density
    private val baseTextSize =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13f, resources.displayMetrics)
    private val touchZone = 48 * density
    private val maxShift = 62 * density

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Fonts.medium
        setShadowLayer(4f, 0f, 1f, 0x80000000.toInt())
    }

    private var touchY = -1f
    private var current: Char? = null
    private var scrubbing = false
    private var wave = 0f
    private var animator: ValueAnimator? = null

    private fun step(): Float = (height - paddingTop - paddingBottom).toFloat() / letters.size

    private fun animateWave(target: Float) {
        animator?.cancel()
        animator = ValueAnimator.ofFloat(wave, target).apply {
            duration = if (target > wave) 160 else 260
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                wave = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val step = step()
        if (step <= 0f) return
        val baseX = width - touchZone / 2f
        letters.forEachIndexed { i, letter ->
            val cy = paddingTop + step * (i + 0.5f)
            var g = 0f
            if (wave > 0f && touchY >= 0f) {
                val d = (cy - touchY) / (step * 3f)
                g = exp(-d * d) * wave
            }
            paint.textSize = baseTextSize * (1f + 0.85f * g)
            paint.color = when {
                scrubbing && letter == current -> accent
                letter in available -> textColor
                else -> Look.withAlpha(textColor, 0x55)
            }
            val y = cy - (paint.descent() + paint.ascent()) / 2f
            canvas.drawText(letter.toString(), baseX - maxShift * g, y, paint)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (event.x < width - touchZone) return false
                parent?.requestDisallowInterceptTouchEvent(true)
                scrubbing = true
                current = null
                downTime = event.eventTime
                downY = event.y
                maxMove = 0f
                animateWave(1f)
                update(event.y)
                return true
            }
            MotionEvent.ACTION_MOVE -> if (scrubbing) {
                maxMove = maxOf(maxMove, kotlin.math.abs(event.y - downY))
                update(event.y)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (scrubbing) {
                scrubbing = false
                if (event.actionMasked == MotionEvent.ACTION_UP) checkTap(event)
                animateWave(0f)
                onScrubEnd?.invoke()
                return true
            }
        }
        return scrubbing
    }

    /** Two quick taps on the strip → [onDoubleTap] (used for "double-tap to lock"). */
    private fun checkTap(event: MotionEvent) {
        val isTap = event.eventTime - downTime < 250 && maxMove < 24 * density
        if (!isTap) {
            lastTapTime = 0
            return
        }
        if (event.eventTime - lastTapTime < 350 && kotlin.math.abs(event.y - lastTapY) < 90 * density) {
            lastTapTime = 0
            onDoubleTap?.invoke()
        } else {
            lastTapTime = event.eventTime
            lastTapY = event.y
        }
    }

    private fun update(y: Float) {
        touchY = y
        val step = step()
        if (step <= 0f) return
        val idx = ((y - paddingTop) / step).toInt().coerceIn(0, letters.size - 1)
        val letter = letters[idx]
        if (letter != current) {
            current = letter
            if (letter in available) {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onLetter?.invoke(letter)
            }
        }
        invalidate()
    }
}
