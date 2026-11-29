package com.karan.strata

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class SettingsActivity : ComponentActivity() {

    private lateinit var prefs: Prefs
    private lateinit var column: LinearLayout
    private lateinit var lockStatus: TextView
    private lateinit var preview: TextView
    private val executor = Executors.newSingleThreadExecutor()

    private val contactsPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            prefs.searchContacts = granted
            rebuild()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Fonts.init(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        prefs = Prefs(this)
        val scroll = ScrollView(this).apply {
            setBackgroundColor(BG)
            isVerticalScrollBarEnabled = false
        }
        column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(column)
        setContentView(scroll)
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            column.setPadding(dp(20), bars.top + dp(16), dp(20), bars.bottom + dp(32))
            insets
        }
        rebuild()
    }

    override fun onResume() {
        super.onResume()
        if (::lockStatus.isInitialized) updateLockStatus()
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdown()
    }

    private fun rebuild() {
        column.removeAllViews()
        column.addView(TextView(this).apply {
            text = "Strata settings"
            typeface = Fonts.light
            textSize = 32f
            setTextColor(Color.WHITE)
            setPadding(0, dp(12), 0, dp(8))
        })

        // ---------------------------------------------------------- appearance
        section("Appearance")
        preview = TextView(this).apply {
            text = "Messages"
            typeface = Fonts.regular
            setPadding(dp(20), dp(18), dp(20), dp(18))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                colors = intArrayOf(0xFF3A3F5C.toInt(), 0xFF6B5A7E.toInt())
                orientation = GradientDrawable.Orientation.TL_BR
            }
        }
        column.addView(preview, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(12) })
        updatePreview()

        sliderRow("Text size", ((prefs.textScale - 0.8f) * 100).roundToInt(), 70) { progress ->
            prefs.textScale = 0.8f + progress / 100f
            updatePreview()
            "${(prefs.textScale * 100).roundToInt()}%"
        }
        colorRow("Text color", TEXT_COLORS, prefs.textColor) {
            prefs.textColor = it
            updatePreview()
        }
        colorRow("Accent color", ACCENT_COLORS, prefs.accentColor) {
            prefs.accentColor = it
            updatePreview()
        }
        switchRow("Show app icons", "Icons next to app names", prefs.showIcons) { prefs.showIcons = it }
        switchRow("Plain icons", "One-color outline icons in your text color", prefs.monoIcons) { prefs.monoIcons = it }
        switchRow("Hide status bar", "Swipe down from the top edge to peek at it", prefs.hideStatusBar) {
            prefs.hideStatusBar = it
        }

        // ---------------------------------------------------------- home
        section("Home")
        switchRow("Suggested apps", "Apps you use often, based on time of day", prefs.showSuggestions) {
            prefs.showSuggestions = it
        }
        actionRow("Hidden apps", "Choose apps to hide from the list and search") { showHiddenAppsDialog() }

        // ---------------------------------------------------------- lock
        section("Quick lock")
        switchRow("Double-tap the alphabet to lock", "Tap the A–Z strip twice quickly", prefs.lockOnScrubberDoubleTap) {
            prefs.lockOnScrubberDoubleTap = it
        }
        switchRow("Double-tap empty space to lock", "Anywhere on the home screen", prefs.lockOnHomeDoubleTap) {
            prefs.lockOnHomeDoubleTap = it
        }
        lockStatus = actionRow("Lock permission", "") {
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } catch (_: Exception) {
            }
        }
        updateLockStatus()

        // ---------------------------------------------------------- search
        section("Search")
        switchRow("Search contacts", "Show matching people when you search", prefs.searchContacts && hasContacts()) { on ->
            if (on && !hasContacts()) {
                contactsPermission.launch(Manifest.permission.READ_CONTACTS)
            } else {
                prefs.searchContacts = on
            }
        }

        // ---------------------------------------------------------- system
        section("System")
        actionRow("Change wallpaper", null) {
            try {
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Wallpaper"))
            } catch (_: Exception) {
            }
        }
        actionRow("Set Strata as default launcher", null) {
            try {
                startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
            } catch (_: Exception) {
            }
        }
        column.addView(TextView(this).apply {
            text = "Strata 2.1 · Lexend font by Bonnie Shaver-Troup & Thomas Jockin (OFL)"
            textSize = 12f
            setTextColor(0x66FFFFFF)
            setPadding(0, dp(28), 0, 0)
        })
    }

    private fun hasContacts() =
        checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    private fun updateLockStatus() {
        lockStatus.text = if (LockService.isEnabled(this)) {
            "On — double-tap locking works"
        } else {
            "Off — tap to turn on Strata in Accessibility"
        }
    }

    private fun updatePreview() {
        val look = Look.from(prefs)
        preview.setTextColor(look.textColor)
        preview.textSize = 24f * look.scale
        preview.setShadowLayer(6f, 0f, 1f, look.shadowColor)
    }

    // ---------------------------------------------------------------- row builders

    private fun section(title: String) {
        column.addView(TextView(this).apply {
            text = title.uppercase()
            typeface = Fonts.medium
            textSize = 12f
            letterSpacing = 0.1f
            setTextColor(prefs.accentColor)
            setPadding(0, dp(28), 0, dp(8))
        })
    }

    private fun rowContainer(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(12), 0, dp(12))
    }

    private fun texts(title: String, subtitle: String?): Pair<LinearLayout, TextView> {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(TextView(this).apply {
            text = title
            typeface = Fonts.regular
            textSize = 16f
            setTextColor(Color.WHITE)
        })
        val sub = TextView(this).apply {
            text = subtitle ?: ""
            typeface = Fonts.regular
            textSize = 13f
            setTextColor(0x99FFFFFF.toInt())
            visibility = if (subtitle == null) View.GONE else View.VISIBLE
        }
        box.addView(sub)
        return box to sub
    }

    @Suppress("UseSwitchCompatOrMaterialCode")
    private fun switchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
        val row = rowContainer()
        val (box, _) = texts(title, subtitle)
        row.addView(box, LinearLayout.LayoutParams(0, WRAP, 1f))
        val sw = Switch(this).apply { isChecked = checked }
        sw.setOnCheckedChangeListener { _, on -> onChange(on) }
        row.addView(sw)
        row.setOnClickListener { sw.toggle() }
        column.addView(row)
    }

    private fun actionRow(title: String, subtitle: String?, onClick: () -> Unit): TextView {
        val row = rowContainer()
        val (box, sub) = texts(title, subtitle)
        row.addView(box, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(TextView(this).apply {
            text = "›"
            textSize = 22f
            setTextColor(0x66FFFFFF)
        })
        row.setOnClickListener { onClick() }
        column.addView(row)
        sub.visibility = View.VISIBLE
        return sub
    }

    private fun sliderRow(title: String, progress: Int, max: Int, onChange: (Int) -> String) {
        val header = rowContainer()
        val (box, _) = texts(title, null)
        header.addView(box, LinearLayout.LayoutParams(0, WRAP, 1f))
        val value = TextView(this).apply {
            typeface = Fonts.medium
            textSize = 14f
            setTextColor(prefs.accentColor)
        }
        header.addView(value)
        column.addView(header)
        val bar = SeekBar(this).apply {
            this.max = max
            this.progress = progress.coerceIn(0, max)
        }
        value.text = "${(prefs.textScale * 100).roundToInt()}%"
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser) value.text = onChange(p)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        column.addView(bar)
    }

    private fun colorRow(title: String, colors: IntArray, selected: Int, onPick: (Int) -> Unit) {
        val header = rowContainer()
        header.addView(texts(title, null).first)
        column.addView(header)
        val strip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val swatches = mutableListOf<View>()
        fun paint(sel: Int) {
            swatches.forEachIndexed { i, v ->
                (v.background as GradientDrawable).setStroke(
                    dp(3),
                    if (colors[i] == sel) prefs.accentColor else 0x33FFFFFF,
                )
            }
        }
        colors.forEach { c ->
            val v = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(c)
                }
                setOnClickListener {
                    onPick(c)
                    paint(c)
                }
            }
            swatches += v
            strip.addView(v, LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(12) })
        }
        paint(selected)
        val hs = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(strip)
        }
        column.addView(hs, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(4) })
    }

    private fun showHiddenAppsDialog() {
        val repo = AppRepository(this)
        executor.execute {
            val apps = repo.loadApps()
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                val hidden = prefs.hidden
                val checked = BooleanArray(apps.size) { apps[it].key in hidden }
                AlertDialog.Builder(this, R.style.Theme_Strata_Dialog)
                    .setTitle("Hidden apps")
                    .setMultiChoiceItems(apps.map { it.label }.toTypedArray(), checked) { _, which, on ->
                        checked[which] = on
                    }
                    .setPositiveButton("Save") { _, _ ->
                        val newHidden = apps.filterIndexed { i, _ -> checked[i] }.map { it.key }.toSet()
                        prefs.hidden = newHidden
                        prefs.favorites = prefs.favorites.filter { it !in newHidden }
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        }
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        val BG = 0xFF101014.toInt()
        val TEXT_COLORS = intArrayOf(
            0xFFFFFFFF.toInt(), 0xFFF5E6D3.toInt(), 0xFFFFD6A5.toInt(), 0xFFFFF3B0.toInt(),
            0xFFC8F7DC.toInt(), 0xFFBDE0FE.toInt(), 0xFFE0C3FC.toInt(), 0xFFFFC8DD.toInt(),
            0xFF9E9E9E.toInt(), 0xFF1B1B1F.toInt(),
        )
        val ACCENT_COLORS = intArrayOf(
            0xFFFFB86B.toInt(), 0xFFFF6B6B.toInt(), 0xFFFFD93D.toInt(), 0xFF6BCB77.toInt(),
            0xFF4D96FF.toInt(), 0xFF9B72FF.toInt(), 0xFFFF7EB6.toInt(), 0xFF2EC4B6.toInt(),
            0xFFFFFFFF.toInt(),
        )
    }
}
