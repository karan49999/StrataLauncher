package com.karan.strata

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** One widget placed on a side page. Width always fills the page; height is user-adjustable. */
class WidgetEntry(val id: Int, var heightDp: Int)

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("strata_prefs", Context.MODE_PRIVATE)

    /** Ordered list of app keys pinned to the home screen. */
    var favorites: List<String>
        get() = sp.getString(KEY_FAVORITES, "").orEmpty().split('|').filter { it.isNotBlank() }
        set(value) = sp.edit().putString(KEY_FAVORITES, value.joinToString("|")).apply()

    var hidden: Set<String>
        get() = sp.getStringSet(KEY_HIDDEN, emptySet()).orEmpty().toSet()
        set(value) = sp.edit().putStringSet(KEY_HIDDEN, HashSet(value)).apply()

    var showIcons: Boolean
        get() = sp.getBoolean(KEY_SHOW_ICONS, true)
        set(value) = sp.edit().putBoolean(KEY_SHOW_ICONS, value).apply()

    /** True once default favorites (phone, messages, browser, camera…) have been picked. */
    var seeded: Boolean
        get() = sp.getBoolean(KEY_SEEDED, false)
        set(value) = sp.edit().putBoolean(KEY_SEEDED, value).apply()

    fun loadWidgets(page: Int): MutableList<WidgetEntry> {
        val raw = sp.getString("widgets_$page", null) ?: return mutableListOf()
        return try {
            val arr = JSONArray(raw)
            MutableList(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                WidgetEntry(o.getInt("id"), o.optInt("h", 180))
            }
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    fun saveWidgets(page: Int, entries: List<WidgetEntry>) {
        val arr = JSONArray()
        entries.forEach { arr.put(JSONObject().put("id", it.id).put("h", it.heightDp)) }
        sp.edit().putString("widgets_$page", arr.toString()).apply()
    }

    private companion object {
        const val KEY_FAVORITES = "favorites"
        const val KEY_HIDDEN = "hidden"
        const val KEY_SHOW_ICONS = "show_icons"
        const val KEY_SEEDED = "seeded"
    }
}
