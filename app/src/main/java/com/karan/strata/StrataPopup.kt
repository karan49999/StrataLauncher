package com.karan.strata

import android.content.Context
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView

/** Rounded, animated, Lexend-styled popup menu used everywhere in the launcher. */
class StrataPopup(private val context: Context) {

    class Item(
        val text: CharSequence,
        val icon: Drawable? = null,
        val destructive: Boolean = false,
        val action: () -> Unit,
    )

    fun show(anchor: View, title: CharSequence?, items: List<Item>) {
        val width = context.dp(250)
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, context.dp(8), 0, context.dp(8))
        }
        var window: PopupWindow? = null

        if (title != null) {
            list.addView(TextView(context).apply {
                text = title
                typeface = Fonts.medium
                textSize = 13f
                setTextColor(Look.POPUP_SUBTEXT)
                setPadding(context.dp(20), context.dp(8), context.dp(20), context.dp(6))
                maxLines = 1
            })
        }

        val ripple = TypedValue().also {
            context.theme.resolveAttribute(android.R.attr.selectableItemBackground, it, true)
        }.resourceId

        items.forEach { item ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(context.dp(20), context.dp(12), context.dp(20), context.dp(12))
                if (ripple != 0) setBackgroundResource(ripple)
                isClickable = true
                setOnClickListener {
                    window?.dismiss()
                    item.action()
                }
            }
            if (item.icon != null) {
                row.addView(ImageView(context).apply { setImageDrawable(item.icon) },
                    LinearLayout.LayoutParams(context.dp(22), context.dp(22)).apply { marginEnd = context.dp(14) })
            }
            row.addView(TextView(context).apply {
                text = item.text
                typeface = Fonts.regular
                textSize = 15f
                maxLines = 1
                setTextColor(if (item.destructive) 0xFFFF8A80.toInt() else Look.POPUP_TEXT)
            })
            list.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            addView(list)
        }
        val maxHeight = (context.resources.displayMetrics.heightPixels * 0.7f).toInt()
        scroll.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val height = minOf(scroll.measuredHeight, maxHeight)

        val popup = PopupWindow(scroll, width, height, true).apply {
            setBackgroundDrawable(GradientDrawable().apply {
                cornerRadius = context.dp(22).toFloat()
                setColor(Look.POPUP_BG)
            })
            elevation = context.dp(16).toFloat()
            isOutsideTouchable = true
            animationStyle = R.style.StrataPopupAnim
        }
        window = popup

        val loc = IntArray(2)
        anchor.getLocationOnScreen(loc)
        val metrics = context.resources.displayMetrics
        val margin = context.dp(12)
        var x = loc[0] + context.dp(8)
        x = x.coerceIn(margin, metrics.widthPixels - width - margin)
        var y = loc[1] + anchor.height
        if (y + height > metrics.heightPixels - context.dp(32)) y = loc[1] - height
        y = y.coerceAtLeast(context.dp(32))
        popup.showAtLocation(anchor, Gravity.NO_GRAVITY, x, y)
    }
}
