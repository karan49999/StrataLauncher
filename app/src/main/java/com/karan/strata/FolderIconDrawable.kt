package com.karan.strata

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

/** A rounded tile showing up to four mini app icons, used for folders. */
class FolderIconDrawable(icons: List<Drawable?>) : Drawable() {
    // Private copies, so changing their bounds never disturbs the real icons elsewhere.
    private val minis: List<Drawable> = icons.filterNotNull().take(4).map {
        it.constantState?.newDrawable()?.mutate() ?: it
    }
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x40FFFFFF }
    private val rect = RectF()

    override fun draw(canvas: Canvas) {
        val b = bounds
        rect.set(b)
        val radius = b.width() * 0.28f
        canvas.drawRoundRect(rect, radius, radius, bg)
        val pad = b.width() * 0.14f
        val gap = b.width() * 0.06f
        val cell = (b.width() - pad * 2 - gap) / 2
        minis.forEachIndexed { i, d ->
            val left = b.left + pad + (i % 2) * (cell + gap)
            val top = b.top + pad + (i / 2) * (cell + gap)
            d.setBounds(left.toInt(), top.toInt(), (left + cell).toInt(), (top + cell).toInt())
            d.draw(canvas)
        }
    }

    override fun setAlpha(alpha: Int) {
        bg.alpha = alpha
        minis.forEach { it.alpha = alpha }
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        bg.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
