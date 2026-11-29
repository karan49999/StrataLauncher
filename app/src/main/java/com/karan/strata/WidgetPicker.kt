package com.karan.strata

import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.graphics.drawable.Drawable
import android.os.UserManager
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Simple built-in widget chooser: every widget from every installed app, grouped by app. */
object WidgetPicker {

    private class Item(val info: AppWidgetProviderInfo, val app: String, val label: String)

    fun show(activity: Activity, manager: AppWidgetManager, onPick: (AppWidgetProviderInfo) -> Unit) {
        val pm = activity.packageManager
        val userManager = activity.getSystemService(UserManager::class.java)
        val providers = userManager.userProfiles.flatMap { user ->
            try {
                manager.getInstalledProvidersForProfile(user)
            } catch (e: Exception) {
                emptyList()
            }
        }
        val items = providers.map { info ->
            val app = try {
                pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString()
            } catch (e: Exception) {
                info.provider.packageName
            }
            Item(info, app, info.loadLabel(pm) ?: "")
        }.sortedWith(compareBy<Item>({ it.app.lowercase() }, { it.label.lowercase() }))

        if (items.isEmpty()) {
            activity.toast("No widgets installed")
            return
        }

        val densityDpi = activity.resources.displayMetrics.densityDpi
        val previews = HashMap<Int, Drawable?>()

        val adapter = object : BaseAdapter() {
            override fun getCount() = items.size
            override fun getItem(position: Int): Any = items[position]
            override fun getItemId(position: Int) = position.toLong()

            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val row = (convertView as? LinearLayout) ?: buildRow(activity)
                val item = items[position]
                val image = row.getChildAt(0) as ImageView
                val texts = row.getChildAt(1) as LinearLayout
                (texts.getChildAt(0) as TextView).text = item.app
                (texts.getChildAt(1) as TextView).text = item.label
                val drawable = previews.getOrPut(position) {
                    try {
                        item.info.loadPreviewImage(activity, densityDpi)
                            ?: item.info.loadIcon(activity, densityDpi)
                    } catch (e: Exception) {
                        null
                    }
                }
                image.setImageDrawable(drawable)
                return row
            }
        }

        AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Choose a widget")
            .setAdapter(adapter) { _, which -> onPick(items[which].info) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun buildRow(activity: Activity): LinearLayout {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(activity.dp(20), activity.dp(10), activity.dp(20), activity.dp(10))
        }
        val image = ImageView(activity).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        row.addView(image, LinearLayout.LayoutParams(activity.dp(84), activity.dp(56)).apply {
            marginEnd = activity.dp(16)
        })
        val texts = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(activity).apply { textSize = 16f })
        texts.addView(TextView(activity).apply {
            textSize = 13f
            alpha = 0.7f
        })
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return row
    }
}
