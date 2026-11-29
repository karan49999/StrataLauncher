package com.karan.strata

import android.appwidget.AppWidgetProviderInfo
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** Shows one app widget live in a pop-up card (swipe right on an app → pick a widget). */
class PeekOverlay(
    private val activity: MainActivity,
    private val container: FrameLayout,
    private val onPin: (Int, AppWidgetProviderInfo) -> Unit,
) {
    private val ctx = activity
    private var current: Pair<Int, AppWidgetProviderInfo>? = null

    private val title = TextView(ctx).apply {
        typeface = Fonts.medium
        textSize = 15f
        setTextColor(Look.POPUP_SUBTEXT)
        setPadding(ctx.dp(8), 0, ctx.dp(8), ctx.dp(12))
        maxLines = 1
    }
    private val widgetFrame = FrameLayout(ctx)
    private val pin = TextView(ctx).apply {
        text = "Keep on a widget page"
        typeface = Fonts.regular
        textSize = 13f
        setTextColor(Look.POPUP_SUBTEXT)
        gravity = Gravity.CENTER
        setPadding(0, ctx.dp(14), 0, ctx.dp(2))
        setOnClickListener {
            val c = current ?: return@setOnClickListener
            close(keepWidget = true)
            onPin(c.first, c.second)
        }
    }

    private val card = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(ctx.dp(12), ctx.dp(18), ctx.dp(12), ctx.dp(14))
        background = GradientDrawable().apply {
            cornerRadius = ctx.dp(28).toFloat()
            setColor(Look.POPUP_BG)
        }
        elevation = ctx.dp(16).toFloat()
        isClickable = true
        addView(title)
        addView(widgetFrame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(pin)
    }

    init {
        container.setBackgroundColor(0x99000000.toInt())
        container.setOnClickListener { close() }
        container.addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply {
            marginStart = ctx.dp(14)
            marginEnd = ctx.dp(14)
        })
    }

    val isOpen: Boolean get() = container.visibility == View.VISIBLE

    fun show(id: Int, info: AppWidgetProviderInfo) {
        current = id to info
        title.text = info.loadLabel(ctx.packageManager)
        widgetFrame.removeAllViews()

        val density = ctx.resources.displayMetrics.density
        val maxDp = (ctx.resources.displayMetrics.heightPixels * 0.6f / density).toInt()
        val heightDp = (info.minHeight / density + 48).toInt().coerceIn(150, maxDp)
        val widthDp = (ctx.resources.displayMetrics.widthPixels / density).toInt() - 52

        val hostView = activity.widgetHost.createView(ctx, id, info)
        widgetFrame.addView(hostView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(heightDp)))
        try {
            hostView.updateAppWidgetSize(Bundle(), widthDp, heightDp, widthDp, heightDp)
        } catch (_: Exception) {
        }

        container.visibility = View.VISIBLE
        container.alpha = 0f
        container.animate().alpha(1f).setDuration(140).start()
        card.scaleX = 0.92f
        card.scaleY = 0.92f
        card.animate().scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(DecelerateInterpolator(1.6f)).start()
    }

    fun close(keepWidget: Boolean = false) {
        if (!isOpen) return
        current = null
        container.animate().alpha(0f).setDuration(120).withEndAction {
            container.visibility = View.GONE
            if (!keepWidget) widgetFrame.removeAllViews()
        }.start()
        if (keepWidget) widgetFrame.removeAllViews()
    }
}
