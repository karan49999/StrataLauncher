package com.karan.strata

import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.UserManager
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

sealed class WidgetChoice {
    class Builtin(val type: String) : WidgetChoice()
    class System(val info: AppWidgetProviderInfo) : WidgetChoice()
}

/**
 * Widget chooser. With [packageFilter] it shows only that app's widgets with big previews
 * (used when you swipe right on an app).
 */
object WidgetPicker {

    private sealed class Item {
        class Header(val text: String) : Item()
        class Builtin(val b: StrataWidgets.Builtin) : Item()
        class System(val info: AppWidgetProviderInfo, val app: String, val label: String) : Item()
    }

    fun show(
        activity: Activity,
        manager: AppWidgetManager,
        packageFilter: String? = null,
        title: String = "Choose a widget",
        onPick: (WidgetChoice) -> Unit,
    ): Boolean {
        val pm = activity.packageManager
        val userManager = activity.getSystemService(UserManager::class.java)
        val providers = userManager.userProfiles.flatMap { user ->
            try {
                manager.getInstalledProvidersForProfile(user)
            } catch (e: Exception) {
                emptyList()
            }
        }.filter { packageFilter == null || it.provider.packageName == packageFilter }

        val systemItems = providers.map { info ->
            val app = try {
                pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString()
            } catch (e: Exception) {
                info.provider.packageName
            }
            Item.System(info, app, info.loadLabel(pm) ?: "")
        }.sortedWith(compareBy<Item.System>({ it.app.lowercase() }, { it.label.lowercase() }))

        val items = mutableListOf<Item>()
        if (packageFilter == null) {
            items += Item.Header("STRATA WIDGETS")
            StrataWidgets.all.forEach { items += Item.Builtin(it) }
            if (systemItems.isNotEmpty()) items += Item.Header("APP WIDGETS")
        }
        items += systemItems

        if (items.isEmpty()) return false

        val large = packageFilter != null
        val densityDpi = activity.resources.displayMetrics.densityDpi
        val previews = HashMap<Int, Drawable?>()

        val adapter = object : BaseAdapter() {
            override fun getCount() = items.size
            override fun getItem(position: Int): Any = items[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getViewTypeCount() = 2
            override fun getItemViewType(position: Int) = if (items[position] is Item.Header) 0 else 1
            override fun areAllItemsEnabled() = false
            override fun isEnabled(position: Int) = items[position] !is Item.Header

            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val item = items[position]
                if (item is Item.Header) {
                    val tv = (convertView as? TextView) ?: TextView(activity).apply {
                        typeface = Fonts.medium
                        textSize = 12f
                        letterSpacing = 0.08f
                        setTextColor(Prefs.DEFAULT_ACCENT)
                        setPadding(activity.dp(24), activity.dp(18), activity.dp(24), activity.dp(6))
                    }
                    tv.text = item.text
                    return tv
                }
                val row = (convertView as? LinearLayout) ?: buildRow(activity, large)
                val image = row.getChildAt(0) as ImageView
                val texts = row.getChildAt(1) as LinearLayout
                val t1 = texts.getChildAt(0) as TextView
                val t2 = texts.getChildAt(1) as TextView
                when (item) {
                    is Item.Builtin -> {
                        t1.text = item.b.title
                        t2.text = item.b.description
                        image.setImageDrawable(GradientDrawable().apply {
                            cornerRadius = activity.dp(14).toFloat()
                            setColor(0x33FFB86B)
                            setStroke(activity.dp(2), Prefs.DEFAULT_ACCENT)
                        })
                    }
                    is Item.System -> {
                        t1.text = if (large) item.label else item.app
                        t2.text = if (large) sizeText(item.info) else item.label
                        image.setImageDrawable(previews.getOrPut(position) {
                            try {
                                item.info.loadPreviewImage(activity, densityDpi)
                                    ?: item.info.loadIcon(activity, densityDpi)
                            } catch (e: Exception) {
                                null
                            }
                        })
                    }
                    is Item.Header -> {}
                }
                return row
            }
        }

        AlertDialog.Builder(activity, R.style.Theme_Strata_Dialog)
            .setTitle(title)
            .setAdapter(adapter) { _, which ->
                when (val item = items[which]) {
                    is Item.Builtin -> onPick(WidgetChoice.Builtin(item.b.type))
                    is Item.System -> onPick(WidgetChoice.System(item.info))
                    is Item.Header -> {}
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
        return true
    }

    private fun sizeText(info: AppWidgetProviderInfo): String {
        val cellW = ((info.minWidth / 70f) + 0.5f).toInt().coerceAtLeast(1)
        val cellH = ((info.minHeight / 70f) + 0.5f).toInt().coerceAtLeast(1)
        return "Tap to add · about ${cellW}×${cellH}"
    }

    private fun buildRow(activity: Activity, large: Boolean): LinearLayout {
        val row = LinearLayout(activity).apply {
            orientation = if (large) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = if (large) Gravity.CENTER_HORIZONTAL else Gravity.CENTER_VERTICAL
            setPadding(activity.dp(20), activity.dp(12), activity.dp(20), activity.dp(12))
        }
        val image = ImageView(activity).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        if (large) {
            row.addView(image, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(150)).apply {
                bottomMargin = activity.dp(8)
            })
        } else {
            row.addView(image, LinearLayout.LayoutParams(activity.dp(76), activity.dp(52)).apply {
                marginEnd = activity.dp(16)
            })
        }
        val texts = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (large) Gravity.CENTER_HORIZONTAL else Gravity.START
        }
        texts.addView(TextView(activity).apply {
            typeface = Fonts.medium
            textSize = 16f
        })
        texts.addView(TextView(activity).apply {
            typeface = Fonts.regular
            textSize = 13f
            alpha = 0.7f
        })
        row.addView(
            texts,
            if (large) LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            else LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        return row
    }
}
