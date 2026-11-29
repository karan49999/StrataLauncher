package com.karan.strata

import android.content.Context
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

/** One widget placed on a side page. Width always fills the page; height is user-adjustable. */
class WidgetEntry(val id: Int, var heightDp: Int, val type: String = SYSTEM) {
    val isSystem: Boolean get() = type == SYSTEM

    companion object {
        const val SYSTEM = "system"
        const val NOTE = "note"
        const val CLOCK = "clock"
        const val BATTERY = "battery"
        const val SEARCH = "search"
    }
}

/** A folder on the home screen. [apps] holds app keys. */
class Folder(val id: String, var name: String, val apps: MutableList<String>)

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("strata_prefs", Context.MODE_PRIVATE)

    /** Ordered home entries: an app key, or "folder:<id>". */
    var favorites: List<String>
        get() = sp.getString(KEY_FAVORITES, "").orEmpty().split('|').filter { it.isNotBlank() }
        set(value) = sp.edit().putString(KEY_FAVORITES, value.joinToString("|")).apply()

    var hidden: Set<String>
        get() = sp.getStringSet(KEY_HIDDEN, emptySet()).orEmpty().toSet()
        set(value) = sp.edit().putStringSet(KEY_HIDDEN, HashSet(value)).apply()

    var seeded: Boolean
        get() = sp.getBoolean("seeded", false)
        set(value) = sp.edit().putBoolean("seeded", value).apply()

    // ---- appearance
    var showIcons: Boolean
        get() = sp.getBoolean("show_icons", true)
        set(value) = sp.edit().putBoolean("show_icons", value).apply()

    var textScale: Float
        get() = sp.getFloat("text_scale", 1f)
        set(value) = sp.edit().putFloat("text_scale", value).apply()

    var textColor: Int
        get() = sp.getInt("text_color", Color.WHITE)
        set(value) = sp.edit().putInt("text_color", value).apply()

    var accentColor: Int
        get() = sp.getInt("accent_color", DEFAULT_ACCENT)
        set(value) = sp.edit().putInt("accent_color", value).apply()

    var monoIcons: Boolean
        get() = sp.getBoolean("mono_icons", true)
        set(value) = sp.edit().putBoolean("mono_icons", value).apply()

    var hideStatusBar: Boolean
        get() = sp.getBoolean("hide_status_bar", true)
        set(value) = sp.edit().putBoolean("hide_status_bar", value).apply()

    // ---- behaviour
    var showSuggestions: Boolean
        get() = sp.getBoolean("show_suggestions", true)
        set(value) = sp.edit().putBoolean("show_suggestions", value).apply()

    var lockOnScrubberDoubleTap: Boolean
        get() = sp.getBoolean("lock_scrubber_dt", true)
        set(value) = sp.edit().putBoolean("lock_scrubber_dt", value).apply()

    var lockOnHomeDoubleTap: Boolean
        get() = sp.getBoolean("lock_home_dt", true)
        set(value) = sp.edit().putBoolean("lock_home_dt", value).apply()

    var searchContacts: Boolean
        get() = sp.getBoolean("search_contacts", true)
        set(value) = sp.edit().putBoolean("search_contacts", value).apply()

    // ---- folders
    fun folders(): MutableList<Folder> {
        val raw = sp.getString("folders", null) ?: return mutableListOf()
        return try {
            val arr = JSONArray(raw)
            MutableList(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                val apps = o.getJSONArray("apps")
                Folder(o.getString("id"), o.getString("name"), MutableList(apps.length()) { apps.getString(it) })
            }
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    fun saveFolders(folders: List<Folder>) {
        val arr = JSONArray()
        folders.forEach { f ->
            arr.put(JSONObject().put("id", f.id).put("name", f.name).put("apps", JSONArray(f.apps)))
        }
        sp.edit().putString("folders", arr.toString()).apply()
    }

    // ---- usage history (for suggestions & search ranking)
    fun recordLaunch(key: String) {
        val history = launchHistory().toMutableList()
        history += key to System.currentTimeMillis()
        val trimmed = history.takeLast(MAX_HISTORY)
        val arr = JSONArray()
        trimmed.forEach { arr.put(JSONObject().put("k", it.first).put("t", it.second)) }
        sp.edit().putString("launches", arr.toString()).apply()
    }

    fun launchHistory(): List<Pair<String, Long>> {
        val raw = sp.getString("launches", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                o.getString("k") to o.getLong("t")
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    // ---- widgets
    fun loadWidgets(page: Int): MutableList<WidgetEntry> {
        val raw = sp.getString("widgets_$page", null) ?: return mutableListOf()
        return try {
            val arr = JSONArray(raw)
            MutableList(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                WidgetEntry(o.getInt("id"), o.optInt("h", 180), o.optString("t", WidgetEntry.SYSTEM))
            }
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    fun saveWidgets(page: Int, entries: List<WidgetEntry>) {
        val arr = JSONArray()
        entries.forEach { arr.put(JSONObject().put("id", it.id).put("h", it.heightDp).put("t", it.type)) }
        sp.edit().putString("widgets_$page", arr.toString()).apply()
    }

    /** Built-in Strata widgets use negative ids so they never clash with system widget ids. */
    fun nextCustomWidgetId(): Int {
        val id = sp.getInt("next_custom_id", -1)
        sp.edit().putInt("next_custom_id", id - 1).apply()
        return id
    }

    /** Widget ids bound just for the "swipe right on an app" pop-up, keyed by provider. */
    fun peekWidgetId(key: String): Int = sp.getInt("peek_$key", -1)
    fun setPeekWidgetId(key: String, id: Int) = sp.edit().putInt("peek_$key", id).apply()
    fun removePeekWidget(key: String) = sp.edit().remove("peek_$key").apply()

    fun noteText(id: Int): String = sp.getString("note_$id", "").orEmpty()
    fun setNoteText(id: Int, text: String) = sp.edit().putString("note_$id", text).apply()

    companion object {
        const val FOLDER_PREFIX = "folder:"
        val DEFAULT_ACCENT = 0xFFFFB86B.toInt()
        private const val KEY_FAVORITES = "favorites"
        private const val KEY_HIDDEN = "hidden"
        private const val MAX_HISTORY = 400
    }
}
