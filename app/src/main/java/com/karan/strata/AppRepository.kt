package com.karan.strata

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.os.UserHandle
import android.os.UserManager
import java.text.Normalizer

class AppInfo(
    val label: String,
    val component: ComponentName,
    val user: UserHandle,
    userSerial: Long,
    val icon: Drawable?,
    /** Android 13+ "themed icon" layer, used for plain monochrome icons. */
    val monoLayer: Drawable? = null,
) {
    val packageName: String get() = component.packageName
    val key: String = "${component.flattenToString()}#$userSerial"
    val section: Char = sectionOf(label)

    companion object {
        /** '#' for digits/symbols/non-Latin, otherwise the un-accented capital letter. */
        fun sectionOf(label: String): Char {
            val first = label.trim().firstOrNull() ?: return '#'
            val base = Normalizer.normalize(first.toString(), Normalizer.Form.NFD)
                .firstOrNull()?.uppercaseChar() ?: return '#'
            return if (base in 'A'..'Z') base else '#'
        }

        fun sectionOrder(c: Char): Int = if (c == '#') 0 else c - 'A' + 1
    }
}

class AppRepository(private val context: Context) {
    val launcherApps: LauncherApps = context.getSystemService(LauncherApps::class.java)
    private val userManager: UserManager = context.getSystemService(UserManager::class.java)

    /** Loads every launchable activity for all profiles (incl. work profile). Call off the main thread. */
    fun loadApps(): List<AppInfo> {
        val result = mutableListOf<AppInfo>()
        for (user in userManager.userProfiles) {
            val serial = userManager.getSerialNumberForUser(user)
            val activities = try {
                launcherApps.getActivityList(null, user)
            } catch (e: Exception) {
                emptyList()
            }
            for (a in activities) {
                if (a.componentName.packageName == context.packageName) continue
                val icon = try { a.getBadgedIcon(0) } catch (e: Exception) { null }
                val mono = if (Build.VERSION.SDK_INT >= 33) {
                    try { (a.getIcon(0) as? AdaptiveIconDrawable)?.monochrome } catch (e: Exception) { null }
                } else {
                    null
                }
                result += AppInfo(a.label.toString(), a.componentName, user, serial, icon, mono)
            }
        }
        return result.sortedWith(
            compareBy<AppInfo>({ AppInfo.sectionOrder(it.section) }, { it.label.lowercase() })
        )
    }

    fun launch(app: AppInfo, bounds: Rect?, options: Bundle?) {
        launcherApps.startMainActivity(app.component, app.user, bounds, options)
    }

    fun openAppInfo(app: AppInfo) {
        launcherApps.startAppDetailsActivity(app.component, app.user, null, null)
    }

    /** App shortcuts (only available once Strata is the default launcher). */
    fun shortcutsFor(app: AppInfo): List<ShortcutInfo> = try {
        if (!launcherApps.hasShortcutHostPermission()) {
            emptyList()
        } else {
            val query = LauncherApps.ShortcutQuery()
                .setPackage(app.packageName)
                .setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                )
            launcherApps.getShortcuts(query, app.user).orEmpty().sortedBy { it.rank }
        }
    } catch (e: Exception) {
        emptyList()
    }

    fun startShortcut(shortcut: ShortcutInfo) {
        launcherApps.startShortcut(shortcut, null, null)
    }
}
