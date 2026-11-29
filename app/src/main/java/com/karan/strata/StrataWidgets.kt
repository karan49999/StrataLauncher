package com.karan.strata

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.provider.AlarmClock
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged

/** Widgets built into Strata itself (no other app needed). */
object StrataWidgets {

    class Builtin(val type: String, val title: String, val description: String)

    val all = listOf(
        Builtin(WidgetEntry.NOTE, "Note", "A sticky note you can type in"),
        Builtin(WidgetEntry.CLOCK, "Big clock", "Time and date in Lexend"),
        Builtin(WidgetEntry.BATTERY, "Battery", "Charge level and charging status"),
        Builtin(WidgetEntry.SEARCH, "Search bar", "Apps, contacts and web in one place"),
    )

    fun title(type: String) = all.firstOrNull { it.type == type }?.title ?: "Widget"

    fun defaultHeightDp(type: String): Int = when (type) {
        WidgetEntry.NOTE -> 190
        WidgetEntry.CLOCK -> 150
        WidgetEntry.BATTERY -> 112
        WidgetEntry.SEARCH -> 60
        else -> 160
    }

    fun cardBackground(context: Context) = GradientDrawable().apply {
        cornerRadius = context.dp(26).toFloat()
        setColor(0x59000000)
        setStroke(context.dp(1), 0x22FFFFFF)
    }

    /**
     * Builds the widget. [onMenu] opens the widget's options (resize/move/remove);
     * it's wired to long-press, and to a "⋯" button on the note.
     */
    fun create(activity: MainActivity, entry: WidgetEntry, prefs: Prefs, look: Look, onMenu: (View) -> Unit): View {
        val ctx: Context = activity
        val card = FrameLayout(ctx).apply {
            background = cardBackground(ctx)
            setOnLongClickListener {
                onMenu(it)
                true
            }
        }
        when (entry.type) {
            WidgetEntry.NOTE -> {
                val column = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                val bar = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(ctx.dp(20), ctx.dp(12), ctx.dp(8), 0)
                }
                bar.addView(TextView(ctx).apply {
                    text = "Note"
                    typeface = Fonts.medium
                    textSize = 13f
                    setTextColor(look.accent)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                bar.addView(TextView(ctx).apply {
                    text = "⋯"
                    textSize = 20f
                    setTextColor(look.secondaryColor)
                    setPadding(ctx.dp(12), 0, ctx.dp(12), 0)
                    setOnClickListener { onMenu(card) }
                })
                val edit = EditText(ctx).apply {
                    setText(prefs.noteText(entry.id))
                    hint = "Write something…"
                    typeface = Fonts.regular
                    textSize = 16f * look.scale
                    setTextColor(look.textColor)
                    setHintTextColor(look.faintColor)
                    background = null
                    gravity = Gravity.TOP or Gravity.START
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                        InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                    isSingleLine = false
                    setPadding(ctx.dp(20), ctx.dp(4), ctx.dp(20), ctx.dp(16))
                    doAfterTextChanged { prefs.setNoteText(entry.id, it?.toString().orEmpty()) }
                }
                column.addView(bar)
                column.addView(edit, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
                card.addView(column, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }
            WidgetEntry.CLOCK -> {
                val column = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                }
                column.addView(TextClock(ctx).apply {
                    format12Hour = "h:mm"
                    format24Hour = "HH:mm"
                    typeface = Fonts.light
                    textSize = 56f * look.scale
                    includeFontPadding = false
                    setTextColor(look.textColor)
                })
                column.addView(TextClock(ctx).apply {
                    format12Hour = "EEEE, d MMMM"
                    format24Hour = "EEEE, d MMMM"
                    typeface = Fonts.regular
                    textSize = 15f * look.scale
                    setTextColor(look.secondaryColor)
                })
                card.setOnClickListener {
                    try {
                        activity.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS))
                    } catch (_: Exception) {
                    }
                }
                card.addView(column, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }
            WidgetEntry.BATTERY -> {
                card.addView(BatteryWidgetView(ctx, look), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }
            WidgetEntry.SEARCH -> {
                card.background = GradientDrawable().apply {
                    cornerRadius = ctx.dp(30).toFloat()
                    setColor(0x40FFFFFF)
                }
                card.addView(TextView(ctx).apply {
                    text = "Search apps, contacts, web"
                    typeface = Fonts.regular
                    textSize = 16f * look.scale
                    setTextColor(look.secondaryColor)
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(ctx.dp(24), 0, ctx.dp(24), 0)
                }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                card.setOnClickListener { activity.openSearch() }
            }
        }
        return card
    }
}

/** Live battery level with a rounded bar. */
class BatteryWidgetView(context: Context, private val look: Look) : LinearLayout(context) {
    private val percent = TextView(context).apply {
        typeface = Fonts.light
        textSize = 34f * look.scale
        setTextColor(look.textColor)
        includeFontPadding = false
    }
    private val status = TextView(context).apply {
        typeface = Fonts.regular
        textSize = 13f * look.scale
        setTextColor(look.secondaryColor)
    }
    private val bar = BarView(context, look.accent)

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) = update(intent)
    }

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(context.dp(22), context.dp(14), context.dp(22), context.dp(14))
        val top = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.BOTTOM
        }
        top.addView(percent)
        top.addView(status, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            marginStart = context.dp(12)
            bottomMargin = context.dp(4)
        })
        addView(top)
        addView(bar, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(10)).apply { topMargin = context.dp(12) })
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val sticky = context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (sticky != null) update(sticky)
    }

    override fun onDetachedFromWindow() {
        try {
            context.unregisterReceiver(receiver)
        } catch (_: Exception) {
        }
        super.onDetachedFromWindow()
    }

    private fun update(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else 0
        val state = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        percent.text = "$pct%"
        status.text = when (state) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            else -> "On battery"
        }
        bar.progress = pct / 100f
    }

    private class BarView(context: Context, private val fillColor: Int) : View(context) {
        var progress = 0f
            set(value) {
                field = value
                invalidate()
            }
        private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33FFFFFF }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor }
        private val rect = RectF()

        override fun onDraw(canvas: Canvas) {
            val r = height / 2f
            rect.set(0f, 0f, width.toFloat(), height.toFloat())
            canvas.drawRoundRect(rect, r, r, track)
            rect.set(0f, 0f, width * progress.coerceIn(0f, 1f), height.toFloat())
            if (rect.width() > 0) canvas.drawRoundRect(rect, r, r, fill)
        }
    }
}
