package com.karan.strata

import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.os.UserManager
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.TextView

sealed class WidgetChoice {
    class Builtin(val type: String) : WidgetChoice()
    class System(val info: AppWidgetProviderInfo) : WidgetChoice()
}

/**
 * Simple text-only widget chooser. With [packageFilter] it lists just that app's widgets
 * (used when you swipe right on an app).
 */
object WidgetPicker {

    private sealed class Item {
        class Header(val text: String) : Item()
        class Builtin(val b: StrataWidgets.Builtin) : Item()
        class System(val info: AppWidgetProviderInfo, val app: String, val label: String) : Item()
    }

    fun systemWidgetsFor(activity: Activity, manager: AppWidgetManager, packageName: String?): List<AppWidgetProviderInfo> {
        val userManager = activity.getSystemService(UserManager::class.java)
        return userManager.userProfiles.flatMap { user ->
            try {
                manager.getInstalledProvidersForProfile(user)
            } catch (e: Exception) {
                emptyList()
            }
        }.filter { packageName == null || it.provider.packageName == packageName }
    }

    fun show(
        activity: Activity,
        manager: AppWidgetManager,
        packageFilter: String? = null,
        title: String = "Choose a widget",
        onPick: (WidgetChoice) -> Unit,
    ): Boolean {
        val pm = activity.packageManager
        val systemItems = systemWidgetsFor(activity, manager, packageFilter).map { info ->
            val app = try {
                pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString()
            } catch (e: Exception) {
                info.provider.packageName
            }
            Item.System(info, app, info.loadLabel(pm) ?: "Widget")
        }.sortedWith(compareBy<Item.System>({ it.app.lowercase() }, { it.label.lowercase() }))

        val items = mutableListOf<Item>()
        if (packageFilter == null) {
            items += Item.Header("Strata")
            StrataWidgets.all.forEach { items += Item.Builtin(it) }
            var lastApp: String? = null
            systemItems.forEach {
                if (it.app != lastApp) {
                    items += Item.Header(it.app)
                    lastApp = it.app
                }
                items += it
            }
        } else {
            items += systemItems
        }
        if (items.isEmpty()) return false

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
                        letterSpacing = 0.06f
                        setTextColor(Prefs.DEFAULT_ACCENT)
                        setPadding(activity.dp(24), activity.dp(16), activity.dp(24), activity.dp(4))
                    }
                    tv.text = item.text.uppercase()
                    return tv
                }
                val row = (convertView as? LinearLayout) ?: LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(activity.dp(24), activity.dp(12), activity.dp(24), activity.dp(12))
                    addView(TextView(activity).apply {
                        typeface = Fonts.regular
                        textSize = 16f
                    })
                    addView(TextView(activity).apply {
                        typeface = Fonts.regular
                        textSize = 12f
                        alpha = 0.6f
                    })
                }
                val t1 = row.getChildAt(0) as TextView
                val t2 = row.getChildAt(1) as TextView
                when (item) {
                    is Item.Builtin -> {
                        t1.text = item.b.title
                        t2.text = item.b.description
                        t2.visibility = View.VISIBLE
                    }
                    is Item.System -> {
                        t1.text = item.label
                        t2.visibility = View.GONE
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
}
