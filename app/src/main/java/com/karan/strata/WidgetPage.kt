package com.karan.strata

import android.appwidget.AppWidgetProviderInfo
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * A side page (left = 0, right = 1) holding a vertical stack of full-width widgets:
 * app widgets and Strata's own built-in ones.
 * Long-press a widget to resize, reorder, move it to the other page, or remove it.
 */
class WidgetPage(
    private val activity: MainActivity,
    val index: Int,
    private val prefs: Prefs,
) {
    private val ctx = activity
    private val entries: MutableList<WidgetEntry> = prefs.loadWidgets(index)
    var look: Look = Look.from(prefs)

    val root: ScrollView = ScrollView(ctx).apply {
        isFillViewport = true
        isVerticalScrollBarEnabled = false
        clipToPadding = false
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
    }
    private val inner = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val container = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

    private val emptyHint = TextView(ctx).apply {
        text = if (index == 0) {
            "Left widget page\n\nAdd a clock, notes, weather, calendar…\nTip: swipe right on any app to see its widgets."
        } else {
            "Right widget page\n\nAdd music, battery, to-do lists…\nTip: swipe right on any app to see its widgets."
        }
        textSize = 15f
        gravity = Gravity.CENTER
        setLineSpacing(ctx.dp(4).toFloat(), 1f)
        setPadding(ctx.dp(16), ctx.dp(120), ctx.dp(16), ctx.dp(24))
    }

    private val addButton = TextView(ctx).apply {
        text = "+   Add widget"
        typeface = Fonts.medium
        textSize = 16f
        gravity = Gravity.CENTER
        setPadding(0, ctx.dp(14), 0, ctx.dp(14))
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

    fun addEntry(entry: WidgetEntry) {
        if (entry.isSystem && activity.widgetManager.getAppWidgetInfo(entry.id) == null) return
        entries += entry
        save()
        rebuild()
        root.post { root.smoothScrollTo(0, inner.height) }
    }

    fun addSystemWidget(id: Int) {
        val info = activity.widgetManager.getAppWidgetInfo(id) ?: return
        addEntry(WidgetEntry(id, defaultHeightDp(info)))
    }

    fun rebuild() {
        styleChrome()
        container.removeAllViews()
        val manager = activity.widgetManager
        val it = entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            val view: View = if (e.isSystem) {
                val info = manager.getAppWidgetInfo(e.id)
                if (info == null) {
                    it.remove()
                    continue
                }
                createSystemWidgetView(e, info)
            } else {
                StrataWidgets.create(activity, e, prefs, look) { anchor -> showWidgetMenu(e, null, anchor) }
            }
            container.addView(wrap(e, view))
        }
        save()
        emptyHint.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun styleChrome() {
        emptyHint.setTextColor(look.secondaryColor)
        emptyHint.setShadowLayer(6f, 0f, 1f, look.shadowColor)
        addButton.setTextColor(look.textColor)
        addButton.background = GradientDrawable().apply {
            cornerRadius = ctx.dp(28).toFloat()
            setColor(Look.withAlpha(look.textColor, 0x2E))
        }
    }

    private fun wrap(e: WidgetEntry, view: View): View {
        val frame = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH, ctx.dp(e.heightDp)).apply { bottomMargin = ctx.dp(12) }
        }
        (view.parent as? ViewGroup)?.removeView(view)
        frame.addView(view, FrameLayout.LayoutParams(MATCH, MATCH))
        return frame
    }

    private fun createSystemWidgetView(e: WidgetEntry, info: AppWidgetProviderInfo): View {
        val hostView = activity.widgetHost.createView(ctx, e.id, info)
        hostView.setOnLongClickListener {
            showWidgetMenu(e, info, it)
            true
        }
        val density = ctx.resources.displayMetrics.density
        val widthDp = (ctx.resources.displayMetrics.widthPixels / density).toInt() - 32
        try {
            hostView.updateAppWidgetSize(Bundle(), widthDp, e.heightDp, widthDp, e.heightDp)
        } catch (_: Exception) {
        }
        return hostView
    }

    private fun showWidgetMenu(e: WidgetEntry, info: AppWidgetProviderInfo?, anchor: View) {
        val i = entries.indexOf(e)
        val items = mutableListOf(
            StrataPopup.Item("Taller") { resize(e, +40) },
            StrataPopup.Item("Shorter") { resize(e, -40) },
        )
        if (i > 0) items += StrataPopup.Item("Move up") { move(e, -1) }
        if (i in 0 until entries.size - 1) items += StrataPopup.Item("Move down") { move(e, +1) }
        items += StrataPopup.Item(if (index == 0) "Move to right page" else "Move to left page") {
            entries.remove(e)
            save()
            rebuild()
            activity.moveWidgetToPage(e, 1 - index)
        }
        if (info?.configure != null) {
            items += StrataPopup.Item("Widget settings") {
                try {
                    activity.widgetHost.startAppWidgetConfigureActivityForResult(
                        activity, e.id, 0, MainActivity.REQ_RECONFIGURE_WIDGET, null
                    )
                } catch (_: Exception) {
                    ctx.toast("This widget can't be reconfigured")
                }
            }
        }
        items += StrataPopup.Item("Remove", destructive = true) {
            entries.remove(e)
            if (e.isSystem) activity.widgetHost.deleteAppWidgetId(e.id)
            if (e.type == WidgetEntry.NOTE) prefs.setNoteText(e.id, "")
            save()
            rebuild()
        }
        val title = if (info != null) info.loadLabel(ctx.packageManager) else StrataWidgets.title(e.type)
        StrataPopup(ctx).show(anchor, title, items)
    }

    private fun resize(e: WidgetEntry, deltaDp: Int) {
        e.heightDp = (e.heightDp + deltaDp).coerceIn(56, 720)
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
