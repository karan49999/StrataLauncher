package com.karan.strata

import android.appwidget.AppWidgetProviderInfo
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView

/**
 * A side page (left = 0, right = 1) holding a vertical stack of full-width widgets.
 * Long-press a widget to resize, reorder, move it to the other page, or remove it.
 */
class WidgetPage(
    private val activity: MainActivity,
    val index: Int,
    private val prefs: Prefs,
) {
    private val ctx = activity
    private val entries: MutableList<WidgetEntry> = prefs.loadWidgets(index)

    val root: ScrollView = ScrollView(ctx).apply {
        isFillViewport = true
        isVerticalScrollBarEnabled = false
        clipToPadding = false
    }
    private val inner = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val container = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

    private val emptyHint = TextView(ctx).apply {
        text = if (index == 0) {
            "Left widget page\n\nAdd clocks, weather, calendar, notes…\nLong-press a widget later to resize or move it."
        } else {
            "Right widget page\n\nAdd music, fitness, to-do lists…\nLong-press a widget later to resize or move it."
        }
        setTextColor(ctx.getColor(R.color.text_secondary))
        textSize = 15f
        gravity = Gravity.CENTER
        setLineSpacing(ctx.dp(4).toFloat(), 1f)
        setShadowLayer(6f, 0f, 1f, ctx.getColor(R.color.text_shadow))
        setPadding(ctx.dp(16), ctx.dp(120), ctx.dp(16), ctx.dp(24))
    }

    private val addButton = TextView(ctx).apply {
        text = "+   Add widget"
        setTextColor(ctx.getColor(R.color.text_primary))
        textSize = 16f
        gravity = Gravity.CENTER
        setPadding(0, ctx.dp(14), 0, ctx.dp(14))
        background = GradientDrawable().apply {
            cornerRadius = ctx.dp(28).toFloat()
            setColor(0x33FFFFFF)
        }
        setOnClickListener { activity.startAddWidget(index) }
    }

    init {
        inner.addView(container, LinearLayout.LayoutParams(MATCH, WRAP))
        inner.addView(emptyHint, LinearLayout.LayoutParams(MATCH, WRAP))
        inner.addView(addButton, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.dp(8) })
        root.addView(inner, ViewGroup.LayoutParams(MATCH, WRAP))
        applyInsets(0, 0)
        rebuild()
    }

    fun applyInsets(top: Int, bottom: Int) {
        inner.setPadding(ctx.dp(16), top + ctx.dp(24), ctx.dp(16), bottom + ctx.dp(48))
    }

    fun addWidget(id: Int, heightDp: Int? = null) {
        val info = activity.widgetManager.getAppWidgetInfo(id) ?: return
        entries += WidgetEntry(id, heightDp ?: defaultHeightDp(info))
        save()
        rebuild()
        root.post { root.fullScroll(View.FOCUS_DOWN) }
    }

    fun rebuild() {
        container.removeAllViews()
        val manager = activity.widgetManager
        val it = entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            val info = manager.getAppWidgetInfo(e.id)
            if (info == null) {
                it.remove()
                continue
            }
            container.addView(createWidgetView(e, info))
        }
        save()
        emptyHint.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun createWidgetView(e: WidgetEntry, info: AppWidgetProviderInfo): View {
        val hostView = activity.widgetHost.createView(ctx, e.id, info)
        val frame = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH, ctx.dp(e.heightDp)).apply {
                bottomMargin = ctx.dp(12)
            }
        }
        (hostView.parent as? ViewGroup)?.removeView(hostView)
        frame.addView(hostView, FrameLayout.LayoutParams(MATCH, MATCH))
        hostView.setOnLongClickListener {
            showWidgetMenu(e, info, frame)
            true
        }
        val density = ctx.resources.displayMetrics.density
        val widthDp = (ctx.resources.displayMetrics.widthPixels / density).toInt() - 32
        try {
            hostView.updateAppWidgetSize(Bundle(), widthDp, e.heightDp, widthDp, e.heightDp)
        } catch (_: Exception) {
        }
        return frame
    }

    private fun showWidgetMenu(e: WidgetEntry, info: AppWidgetProviderInfo, anchor: View) {
        val popup = PopupMenu(ctx, anchor)
        val m = popup.menu
        m.add(0, 1, 0, "Taller")
        m.add(0, 2, 1, "Shorter")
        if (entries.indexOf(e) > 0) m.add(0, 3, 2, "Move up")
        if (entries.indexOf(e) < entries.size - 1) m.add(0, 4, 3, "Move down")
        m.add(0, 5, 4, if (index == 0) "Move to right page" else "Move to left page")
        if (info.configure != null) m.add(0, 6, 5, "Widget settings")
        m.add(0, 7, 6, "Remove")
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> resize(e, +48)
                2 -> resize(e, -48)
                3 -> move(e, -1)
                4 -> move(e, +1)
                5 -> {
                    entries.remove(e)
                    save()
                    rebuild()
                    activity.moveWidgetToPage(e, 1 - index)
                }
                6 -> try {
                    activity.widgetHost.startAppWidgetConfigureActivityForResult(
                        activity, e.id, 0, MainActivity.REQ_RECONFIGURE_WIDGET, null
                    )
                } catch (_: Exception) {
                    ctx.toast("This widget can't be reconfigured")
                }
                7 -> {
                    entries.remove(e)
                    activity.widgetHost.deleteAppWidgetId(e.id)
                    save()
                    rebuild()
                }
            }
            true
        }
        popup.show()
    }

    private fun resize(e: WidgetEntry, deltaDp: Int) {
        e.heightDp = (e.heightDp + deltaDp).coerceIn(64, 720)
        save()
        rebuild()
    }

    private fun move(e: WidgetEntry, delta: Int) {
        val i = entries.indexOf(e)
        val j = i + delta
        if (i < 0 || j !in entries.indices) return
        entries[i] = entries[j]
        entries[j] = e
        save()
        rebuild()
    }

    private fun save() = prefs.saveWidgets(index, entries)

    private fun defaultHeightDp(info: AppWidgetProviderInfo): Int {
        val density = ctx.resources.displayMetrics.density
        return (info.minHeight / density + 24).toInt().coerceIn(110, 420)
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
