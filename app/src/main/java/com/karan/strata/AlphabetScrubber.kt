package com.karan.strata

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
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

    private val density = resources.displayMetrics.density
    private val baseTextSize =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13f, resources.displayMetrics)
    private val touchZone = 48 * density
    private val maxShift = 62 * density

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setShadowLayer(4f, 0f, 1f, 0x80000000.toInt())
    }
    private val accent = context.getColor(R.color.accent)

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
                letter in available -> Color.WHITE
                else -> 0x55FFFFFF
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
                animateWave(1f)
                update(event.y)
                return true
            }
            MotionEvent.ACTION_MOVE -> if (scrubbing) update(event.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (scrubbing) {
                scrubbing = false
                animateWave(0f)
                onScrubEnd?.invoke()
                return true
            }
        }
        return scrubbing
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
