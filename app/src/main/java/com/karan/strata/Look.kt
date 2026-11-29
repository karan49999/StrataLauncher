package com.karan.strata

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min

/** The user's appearance settings, bundled so views can restyle in one go. */
data class Look(
    val textColor: Int,
    val accent: Int,
    val scale: Float,
    val showIcons: Boolean,
    val monoIcons: Boolean = true,
) {
    val isDarkText: Boolean get() = luminance(textColor) < 0.5
    val shadowColor: Int get() = if (isDarkText) 0x55FFFFFF else 0x99000000.toInt()
    val secondaryColor: Int get() = withAlpha(textColor, 0xCC)
    val faintColor: Int get() = withAlpha(textColor, 0x55)

    companion object {
        fun from(p: Prefs) = Look(p.textColor, p.accentColor, p.textScale, p.showIcons, p.monoIcons)

        fun luminance(c: Int): Double =
            (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) / 255.0

        fun withAlpha(c: Int, alpha: Int): Int = (c and 0x00FFFFFF) or (alpha shl 24)

        /** Colors used by popups/folders, which always sit on a dark card. */
        val POPUP_BG = 0xF21D1D24.toInt()
        val POPUP_TEXT = Color.WHITE
        val POPUP_SUBTEXT = 0xA6FFFFFF.toInt()
    }
}

/**
 * Hands out app icons in the chosen style. Each icon is drawn once into a bitmap and cached;
 * every caller gets its own small drawable around that bitmap, so the same icon can appear in
 * several places (list, suggestions, folders) at once without glitches.
 */
object Icons {
    private const val SIZE = 160
    private val cache = HashMap<String, Bitmap>()

    fun clear() = cache.clear()

    fun forApp(app: AppInfo, look: Look, color: Int = look.textColor): Drawable? {
        if (app.icon == null && app.monoLayer == null) return null
        val key = app.key + "|" + (if (look.monoIcons) color.toString() else "full")
        val bitmap = cache.getOrPut(key) {
            val source: Drawable = if (look.monoIcons) MonoIconDrawable(app.monoLayer, app.icon, color)
            else (app.icon!!.constantState?.newDrawable() ?: app.icon).mutate()
            render(source)
        }
        return BitmapDrawable(Resources.getSystem(), bitmap)
    }

    private fun render(d: Drawable): Bitmap {
        val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        d.setBounds(0, 0, SIZE, SIZE)
        try {
            d.draw(canvas)
        } catch (_: Exception) {
        }
        return bmp
    }
}

/**
 * Plain one-color icon: the app's Android 13 themed (monochrome) layer tinted in your text color.
 * Apps without one get a grey version of their normal icon.
 */
class MonoIconDrawable(layer: Drawable?, fallback: Drawable?, color: Int) : Drawable() {
    private val mono: Drawable? = layer?.let {
        (it.constantState?.newDrawable() ?: it).mutate().apply {
            colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
        }
    }
    private val grey: Drawable? = if (mono != null) null else fallback?.let {
        (it.constantState?.newDrawable() ?: it).mutate().apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
        }
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (mono != null) {
            // The themed layer is 108dp with the glyph in the middle 72dp, so scale it up 1.5×.
            val extra = (b.width() * 0.25f).toInt()
            mono.setBounds(b.left - extra, b.top - extra, b.right + extra, b.bottom + extra)
            mono.draw(canvas)
        } else if (grey != null) {
            grey.bounds = b
            grey.draw(canvas)
        }
    }

    override fun setAlpha(alpha: Int) {
        mono?.alpha = alpha
        grey?.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

object Fonts {
    lateinit var light: Typeface
        private set
    lateinit var regular: Typeface
        private set
    lateinit var medium: Typeface
        private set

    fun init(context: Context) {
        if (::regular.isInitialized) return
        val res = context.applicationContext.resources
        light = res.getFont(R.font.lexend_light)
        regular = res.getFont(R.font.lexend_regular)
        medium = res.getFont(R.font.lexend_medium)
    }
}

/** Ranks apps by how often and how recently you open them, with a boost for the current time of day. */
object Suggestions {
    fun scores(history: List<Pair<String, Long>>, now: Long = System.currentTimeMillis()): Map<String, Double> {
        val cal = Calendar.getInstance()
        val hourNow = cal.get(Calendar.HOUR_OF_DAY)
        val result = HashMap<String, Double>()
        for ((key, time) in history) {
            val ageDays = (now - time) / 86_400_000.0
            var s = exp(-ageDays / 7.0)
            cal.timeInMillis = time
            val diff = abs(cal.get(Calendar.HOUR_OF_DAY) - hourNow)
            if (min(diff, 24 - diff) <= 1) s *= 2.0
            result[key] = (result[key] ?: 0.0) + s
        }
        return result
    }
}
