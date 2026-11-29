package com.karan.strata

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.AlertDialog
import android.app.SearchManager
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {

    companion object {
        private const val WIDGET_HOST_ID = 4242
        private const val REQ_CONFIGURE_WIDGET = 501
        const val REQ_RECONFIGURE_WIDGET = 502
        private const val PAGE_LEFT = 0
        private const val PAGE_HOME = 1
        private const val PAGE_RIGHT = 2
        private const val STATE_PENDING_ID = "pending_widget_id"
        private const val STATE_PENDING_PAGE = "pending_widget_page"
    }

    private lateinit var prefs: Prefs
    private lateinit var repo: AppRepository
    lateinit var widgetHost: LauncherAppWidgetHost
        private set
    lateinit var widgetManager: AppWidgetManager
        private set

    private lateinit var pager: ViewPager2
    private lateinit var dots: LinearLayout
    private lateinit var homeView: HomeGestureLayout
    private lateinit var homeContent: View
    private lateinit var appList: RecyclerView
    private lateinit var listManager: LinearLayoutManager
    private lateinit var scrubber: AlphabetScrubber
    private lateinit var emptyHint: TextView
    private lateinit var homeAdapter: AppListAdapter

    private lateinit var searchOverlay: View
    private lateinit var searchInput: EditText
    private lateinit var searchAdapter: AppListAdapter

    private val widgetPages = mutableListOf<WidgetPage>() // [0] = left, [1] = right

    private var allApps: List<AppInfo> = emptyList()
    private var showingAll = false

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var pendingPage = 0

    private val bindWidgetLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) configureOrAddPending() else cancelPendingWidget()
        }

    private val packageCallback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String?, user: UserHandle?) = reloadApps()
        override fun onPackageAdded(packageName: String?, user: UserHandle?) = reloadApps()
        override fun onPackageChanged(packageName: String?, user: UserHandle?) = reloadApps()
        override fun onPackagesAvailable(packageNames: Array<out String>?, user: UserHandle?, replacing: Boolean) =
            reloadApps()
        override fun onPackagesUnavailable(packageNames: Array<out String>?, user: UserHandle?, replacing: Boolean) =
            reloadApps()
    }

    // ---------------------------------------------------------------- lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)

        prefs = Prefs(this)
        repo = AppRepository(this)
        widgetManager = AppWidgetManager.getInstance(this)
        widgetHost = LauncherAppWidgetHost(applicationContext, WIDGET_HOST_ID)

        savedInstanceState?.let {
            pendingWidgetId = it.getInt(STATE_PENDING_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            pendingPage = it.getInt(STATE_PENDING_PAGE, 0)
        }

        setupHome()
        setupSearch()
        setupPager()
        setupInsets()
        setupBack()

        repo.launcherApps.registerCallback(packageCallback, mainHandler)
        reloadApps()
    }

    override fun onStart() {
        super.onStart()
        try {
            widgetHost.startListening()
        } catch (_: Exception) {
        }
    }

    override fun onStop() {
        super.onStop()
        try {
            widgetHost.stopListening()
        } catch (_: Exception) {
        }
        // Coming back to the launcher should feel fresh.
        closeSearch()
        showFavorites()
    }

    override fun onDestroy() {
        super.onDestroy()
        repo.launcherApps.unregisterCallback(packageCallback)
        executor.shutdown()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_PENDING_ID, pendingWidgetId)
        outState.putInt(STATE_PENDING_PAGE, pendingPage)
    }

    /** Home button pressed while we're already in front. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_MAIN) {
            closeSearch()
            if (pager.currentItem != PAGE_HOME) pager.setCurrentItem(PAGE_HOME, true) else showFavorites()
        }
    }

    // ---------------------------------------------------------------- home page

    private fun setupHome() {
        homeView = layoutInflater.inflate(R.layout.page_home, null) as HomeGestureLayout
        homeContent = homeView.findViewById(R.id.home_content)
        appList = homeView.findViewById(R.id.app_list)
        scrubber = homeView.findViewById(R.id.scrubber)
        emptyHint = homeView.findViewById(R.id.empty_hint)

        listManager = LinearLayoutManager(this)
        appList.layoutManager = listManager
        homeAdapter = AppListAdapter(
            large = true,
            onClick = { app, v -> launch(app, v) },
            onLongClick = { app, v -> showAppMenu(app, v) },
        )
        homeAdapter.showIcons = prefs.showIcons
        appList.adapter = homeAdapter

        homeView.findViewById<View>(R.id.clock).apply {
            setOnClickListener { safeStart(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
            setOnLongClickListener { showSettings(); true }
        }
        homeView.findViewById<View>(R.id.date).setOnClickListener {
            safeStart(Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time")))
        }

        homeView.canScrollUp = { appList.canScrollVertically(-1) }
        homeView.canScrollDown = { appList.canScrollVertically(1) }
        homeView.onSwipeDown = { if (showingAll) showFavorites() else expandNotifications() }
        homeView.onSwipeUp = { openSearch() }
        homeView.onLongPressEmpty = { showSettings() }

        scrubber.onLetter = { letter -> showAllAt(letter) }
    }

    private fun visibleApps(): List<AppInfo> {
        val hidden = prefs.hidden
        return allApps.filter { it.key !in hidden }
    }

    private fun favoriteApps(): List<AppInfo> {
        val byKey = allApps.associateBy { it.key }
        return prefs.favorites.mapNotNull { byKey[it] }
    }

    private fun buildAllRows(): List<Row> {
        val rows = mutableListOf<Row>()
        var last: Char? = null
        for (app in visibleApps()) {
            if (app.section != last) {
                rows += Row.Header(app.section)
                last = app.section
            }
            rows += Row.App(app)
        }
        return rows
    }

    private fun refreshHome() {
        scrubber.available = visibleApps().map { it.section }.toSet()
        if (showingAll) {
            homeAdapter.submit(buildAllRows())
            emptyHint.visibility = View.GONE
        } else {
            val favs = favoriteApps()
            homeAdapter.submit(favs.map { Row.App(it) })
            emptyHint.visibility = if (favs.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    private fun showAllAt(letter: Char) {
        if (!showingAll) {
            showingAll = true
            refreshHome()
            appList.alpha = 0.3f
            appList.animate().alpha(1f).setDuration(150).start()
        }
        val pos = homeAdapter.rows.indexOfFirst { it is Row.Header && it.letter == letter }
        if (pos >= 0) listManager.scrollToPositionWithOffset(pos, 0)
    }

    private fun showFavorites() {
        if (!showingAll) return
        showingAll = false
        refreshHome()
        listManager.scrollToPosition(0)
    }

    private fun reloadApps() {
        executor.execute {
            val apps = repo.loadApps()
            mainHandler.post {
                allApps = apps
                seedFavoritesIfNeeded()
                refreshHome()
                if (searchOverlay.visibility == View.VISIBLE) updateSearch(searchInput.text.toString())
            }
        }
    }

    /** First run: pre-fill favorites with the phone, messages, browser, camera and gallery apps. */
    private fun seedFavoritesIfNeeded() {
        if (prefs.seeded || allApps.isEmpty()) return
        prefs.seeded = true
        val intents = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER),
            Intent(MediaStore.ACTION_IMAGE_CAPTURE),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY),
        )
        val me = Process.myUserHandle()
        val keys = intents.mapNotNull { intent ->
            val pkg = try {
                packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
            } catch (e: Exception) {
                null
            }
            if (pkg == null || pkg == "android") null
            else allApps.firstOrNull { it.packageName == pkg && it.user == me }?.key
        }.distinct()
        prefs.favorites = keys
    }

    // ---------------------------------------------------------------- app actions

    private fun launch(app: AppInfo, view: View?) {
        try {
            var bounds: Rect? = null
            var options: Bundle? = null
            if (view != null) {
                val loc = IntArray(2)
                view.getLocationOnScreen(loc)
                bounds = Rect(loc[0], loc[1], loc[0] + view.width, loc[1] + view.height)
                options = ActivityOptions.makeClipRevealAnimation(view, 0, 0, view.width, view.height).toBundle()
            }
            repo.launch(app, bounds, options)
        } catch (e: Exception) {
            toast("Couldn't open ${app.label}")
        }
    }

    private fun showAppMenu(app: AppInfo, anchor: View) {
        val popup = PopupMenu(this, anchor)
        val menu = popup.menu
        val favorites = prefs.favorites
        val isFav = app.key in favorites

        val shortcuts = repo.shortcutsFor(app).take(4)
        shortcuts.forEachIndexed { i, s ->
            menu.add(0, 100 + i, i, s.shortLabel ?: s.longLabel ?: "Shortcut")
        }
        menu.add(1, 1, 10, if (isFav) "Remove from favorites" else "Add to favorites")
        if (isFav && !showingAll) {
            val idx = favorites.indexOf(app.key)
            if (idx > 0) menu.add(1, 2, 11, "Move up")
            if (idx < favorites.size - 1) menu.add(1, 3, 12, "Move down")
        }
        menu.add(1, 4, 13, "App info")
        menu.add(1, 5, 14, "Hide app")
        menu.add(1, 6, 15, "Uninstall")

        popup.setOnMenuItemClickListener { item ->
            when (val id = item.itemId) {
                1 -> toggleFavorite(app)
                2 -> moveFavorite(app, -1)
                3 -> moveFavorite(app, +1)
                4 -> try { repo.openAppInfo(app) } catch (_: Exception) { }
                5 -> hideApp(app)
                6 -> safeStart(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.packageName, null)))
                else -> if (id >= 100) {
                    try {
                        repo.startShortcut(shortcuts[id - 100])
                    } catch (_: Exception) {
                        toast("Shortcut unavailable")
                    }
                }
            }
            true
        }
        popup.show()
    }

    private fun toggleFavorite(app: AppInfo) {
        val list = prefs.favorites.toMutableList()
        if (!list.remove(app.key)) {
            list += app.key
            toast("Added ${app.label} to favorites")
        }
        prefs.favorites = list
        refreshHome()
    }

    private fun moveFavorite(app: AppInfo, delta: Int) {
        val list = prefs.favorites.toMutableList()
        val i = list.indexOf(app.key)
        val j = i + delta
        if (i < 0 || j !in list.indices) return
        list[i] = list[j]
        list[j] = app.key
        prefs.favorites = list
        refreshHome()
    }

    private fun hideApp(app: AppInfo) {
        prefs.hidden = prefs.hidden + app.key
        prefs.favorites = prefs.favorites - app.key
        refreshHome()
        toast("${app.label} hidden. Long-press empty space → Unhide apps to restore.")
    }

    // ---------------------------------------------------------------- search

    private fun setupSearch() {
        searchOverlay = findViewById(R.id.search_overlay)
        searchInput = findViewById(R.id.search_input)
        val results = findViewById<RecyclerView>(R.id.search_results)
        results.layoutManager = LinearLayoutManager(this)
        searchAdapter = AppListAdapter(
            large = false,
            onClick = { app, v ->
                closeSearch()
                launch(app, v)
            },
            onLongClick = { app, v -> showAppMenu(app, v) },
        )
        searchAdapter.showIcons = prefs.showIcons
        results.adapter = searchAdapter

        searchInput.doAfterTextChanged { updateSearch(it?.toString().orEmpty()) }
        searchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                val query = searchInput.text.toString().trim()
                val first = if (query.isEmpty()) null else searchAdapter.firstApp()
                when {
                    first != null -> {
                        closeSearch()
                        launch(first, null)
                    }
                    query.isNotEmpty() -> webSearch(query)
                }
                true
            } else {
                false
            }
        }
    }

    private fun updateSearch(raw: String) {
        val query = raw.trim()
        val apps = if (query.isEmpty()) {
            visibleApps()
        } else {
            visibleApps()
                .filter { it.label.contains(query, ignoreCase = true) }
                .sortedBy { if (it.label.startsWith(query, ignoreCase = true)) 0 else 1 }
        }
        val rows = mutableListOf<Row>()
        apps.forEach { rows += Row.App(it) }
        if (query.isNotEmpty()) rows += Row.Action("Search the web for “$query”") { webSearch(query) }
        searchAdapter.submit(rows)
    }

    private fun openSearch() {
        if (searchOverlay.visibility == View.VISIBLE) return
        searchInput.setText("")
        updateSearch("")
        searchOverlay.alpha = 0f
        searchOverlay.visibility = View.VISIBLE
        searchOverlay.animate().alpha(1f).setDuration(150).start()
        searchInput.requestFocus()
        searchInput.postDelayed({
            getSystemService(InputMethodManager::class.java)
                .showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT)
        }, 80)
    }

    private fun closeSearch() {
        if (!::searchOverlay.isInitialized || searchOverlay.visibility != View.VISIBLE) return
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(searchInput.windowToken, 0)
        searchInput.clearFocus()
        searchOverlay.visibility = View.GONE
    }

    private fun webSearch(query: String) {
        closeSearch()
        val intent = Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query)
        try {
            startActivity(intent)
        } catch (e: Exception) {
            safeStart(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(query))))
        }
    }

    // ---------------------------------------------------------------- pages & widgets

    private fun setupPager() {
        pager = findViewById(R.id.pager)
        dots = findViewById(R.id.page_dots)

        widgetPages += WidgetPage(this, 0, prefs)
        widgetPages += WidgetPage(this, 1, prefs)
        val pages = listOf<View>(widgetPages[0].root, homeView, widgetPages[1].root)

        pager.adapter = PagesAdapter(pages)
        pager.offscreenPageLimit = 2
        pager.setCurrentItem(PAGE_HOME, false)

        repeat(pages.size) {
            val dot = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(0xFFFFFFFF.toInt())
                }
            }
            dots.addView(dot, LinearLayout.LayoutParams(dp(6), dp(6)).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            })
        }
        updateDots(PAGE_HOME)
        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                updateDots(position)
                if (position != PAGE_HOME) showFavorites()
            }
        })
    }

    private fun updateDots(selected: Int) {
        for (i in 0 until dots.childCount) {
            dots.getChildAt(i).alpha = if (i == selected) 0.95f else 0.35f
        }
    }

    /** Called by a WidgetPage's "+ Add widget" button and from settings. */
    fun startAddWidget(page: Int) {
        WidgetPicker.show(this, widgetManager) { provider ->
            pendingPage = page
            val id = widgetHost.allocateAppWidgetId()
            pendingWidgetId = id
            val bound = try {
                widgetManager.bindAppWidgetIdIfAllowed(id, provider.profile, provider.provider, null)
            } catch (e: Exception) {
                false
            }
            if (bound) {
                configureOrAddPending()
            } else {
                // Android asks the user once: "Allow Strata to create widgets?"
                val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider.provider)
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, provider.profile)
                }
                try {
                    bindWidgetLauncher.launch(intent)
                } catch (e: Exception) {
                    cancelPendingWidget()
                    toast("Couldn't add that widget")
                }
            }
        }
    }

    private fun configureOrAddPending() {
        val id = pendingWidgetId
        val info = widgetManager.getAppWidgetInfo(id)
        if (info == null) {
            cancelPendingWidget()
            return
        }
        if (info.configure != null) {
            try {
                widgetHost.startAppWidgetConfigureActivityForResult(this, id, 0, REQ_CONFIGURE_WIDGET, null)
                return
            } catch (_: Exception) {
                // Some config screens can't be launched by third-party launchers; add it anyway.
            }
        }
        addPendingWidget()
    }

    private fun addPendingWidget() {
        val id = pendingWidgetId
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return
        pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
        widgetPages[pendingPage].addWidget(id)
        pager.setCurrentItem(if (pendingPage == 0) PAGE_LEFT else PAGE_RIGHT, true)
    }

    private fun cancelPendingWidget() {
        if (pendingWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            widgetHost.deleteAppWidgetId(pendingWidgetId)
        }
        pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    }

    fun moveWidgetToPage(entry: WidgetEntry, page: Int) {
        widgetPages[page].addWidget(entry.id, entry.heightDp)
        pager.setCurrentItem(if (page == 0) PAGE_LEFT else PAGE_RIGHT, true)
    }

    @Deprecated("Needed for AppWidgetHost.startAppWidgetConfigureActivityForResult")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQ_CONFIGURE_WIDGET -> if (resultCode == RESULT_OK) addPendingWidget() else cancelPendingWidget()
            REQ_RECONFIGURE_WIDGET -> widgetPages.forEach { it.rebuild() }
        }
    }

    // ---------------------------------------------------------------- settings

    private fun showSettings() {
        val items = arrayOf(
            if (prefs.showIcons) "Hide app icons" else "Show app icons",
            "Add widget to left page",
            "Add widget to right page",
            "Unhide apps",
            "Change wallpaper",
            "Set Strata as default launcher",
        )
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Strata")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> {
                        prefs.showIcons = !prefs.showIcons
                        homeAdapter.showIcons = prefs.showIcons
                        searchAdapter.showIcons = prefs.showIcons
                    }
                    1 -> startAddWidget(0)
                    2 -> startAddWidget(1)
                    3 -> showUnhideDialog()
                    4 -> safeStart(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Wallpaper"))
                    5 -> safeStart(Intent(Settings.ACTION_HOME_SETTINGS))
                }
            }
            .show()
    }

    private fun showUnhideDialog() {
        val hidden = prefs.hidden
        val apps = allApps.filter { it.key in hidden }
        if (apps.isEmpty()) {
            toast("No hidden apps")
            return
        }
        val checked = BooleanArray(apps.size)
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Unhide apps")
            .setMultiChoiceItems(apps.map { it.label }.toTypedArray(), checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton("Unhide") { _, _ ->
                val restore = apps.filterIndexed { i, _ -> checked[i] }.map { it.key }.toSet()
                prefs.hidden = prefs.hidden - restore
                refreshHome()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------------------------------------------------------------- system glue

    private fun setupInsets() {
        val root = findViewById<View>(R.id.root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())

            homeContent.setPadding(dp(28), bars.top + dp(36), 0, bars.bottom + dp(16))
            (scrubber.layoutParams as FrameLayout.LayoutParams).apply {
                topMargin = bars.top + dp(150)
                bottomMargin = bars.bottom + dp(56)
            }
            scrubber.requestLayout()
            widgetPages.forEach { it.applyInsets(bars.top, bars.bottom) }
            searchOverlay.setPadding(0, bars.top, 0, maxOf(bars.bottom, ime.bottom))
            (dots.layoutParams as FrameLayout.LayoutParams).bottomMargin = bars.bottom + dp(10)
            dots.requestLayout()
            insets
        }
    }

    private fun setupBack() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    searchOverlay.visibility == View.VISIBLE -> closeSearch()
                    showingAll -> showFavorites()
                    pager.currentItem != PAGE_HOME -> pager.setCurrentItem(PAGE_HOME, true)
                }
            }
        })
    }

    @SuppressLint("WrongConstant", "PrivateApi")
    private fun expandNotifications() {
        try {
            val service = getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager")
                .getMethod("expandNotificationsPanel")
                .invoke(service)
        } catch (_: Exception) {
        }
    }

    private fun safeStart(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: Exception) {
            toast("No app can handle that")
        }
    }

    /** ViewPager2 adapter that just hosts three pre-built page views. */
    private class PagesAdapter(private val pages: List<View>) :
        RecyclerView.Adapter<PagesAdapter.Holder>() {

        class Holder(val frame: FrameLayout) : RecyclerView.ViewHolder(frame)

        override fun getItemCount() = pages.size
        override fun getItemViewType(position: Int) = position

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val frame = FrameLayout(parent.context).apply {
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
            }
            return Holder(frame)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val page = pages[position]
            if (page.parent === holder.frame) return
            (page.parent as? ViewGroup)?.removeView(page)
            holder.frame.removeAllViews()
            holder.frame.addView(
                page,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
            )
        }
    }
}
