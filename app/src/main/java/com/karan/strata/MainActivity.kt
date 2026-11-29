package com.karan.strata

import android.Manifest
import android.app.ActivityOptions
import android.app.AlertDialog
import android.app.SearchManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ClipData
import android.content.ClipboardManager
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
import android.provider.ContactsContract
import android.provider.MediaStore
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.abs

class MainActivity : ComponentActivity() {

    companion object {
        private const val WIDGET_HOST_ID = 4242
        private const val REQ_CONFIGURE_WIDGET = 501
        const val REQ_RECONFIGURE_WIDGET = 502
        const val WIDGET_PAGES = 4
        /** Home + 4 widget pages, repeated so swiping loops forever. */
        private const val REAL_PAGES = WIDGET_PAGES + 1
        private const val LOOP = 4000
        private const val START = (LOOP / 2) * REAL_PAGES
        /** Left-to-right order of the page dots (real page indices; 0 = home). */
        private val DOT_ORDER = intArrayOf(3, 4, 0, 1, 2)
        private const val STATE_PENDING_ID = "pending_widget_id"
        private const val STATE_PENDING_PAGE = "pending_widget_page"
        private const val STATE_PENDING_PEEK = "pending_widget_peek"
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
    private lateinit var headerView: View
    private lateinit var clock: TextClock
    private lateinit var date: TextClock
    private lateinit var suggestionsRow: LinearLayout
    private lateinit var appList: RecyclerView
    private lateinit var listManager: LinearLayoutManager
    private lateinit var scrubber: AlphabetScrubber
    private lateinit var emptyHint: TextView
    private lateinit var homeAdapter: AppListAdapter

    private lateinit var searchOverlay: View
    private lateinit var searchInput: EditText
    private lateinit var searchAdapter: AppListAdapter
    private lateinit var folderOverlay: FolderOverlay
    private lateinit var peekOverlay: PeekOverlay

    private val widgetPages = mutableListOf<WidgetPage>() // widget pages 1–4

    private var allApps: List<AppInfo> = emptyList()
    private var showingAll = false
    private var pendingLetter: Char? = null
    private var look: Look? = null
    private var searchSeq = 0

    private val executor = Executors.newSingleThreadExecutor()
    private val searchExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var pendingPage = 0
    /** Non-null while binding a widget for the pop-up instead of a page. */
    private var pendingPeekKey: String? = null

    private val bindWidgetLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) configureOrAddPending() else cancelPendingWidget()
        }

    private val contactsPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            prefs.searchContacts = granted
            if (searchOverlay.visibility == View.VISIBLE) updateSearch(searchInput.text.toString())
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

    // ================================================================ lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Fonts.init(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)

        prefs = Prefs(this)
        repo = AppRepository(this)
        widgetManager = AppWidgetManager.getInstance(this)
        widgetHost = LauncherAppWidgetHost(applicationContext, WIDGET_HOST_ID)

        savedInstanceState?.let {
            pendingWidgetId = it.getInt(STATE_PENDING_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            pendingPage = it.getInt(STATE_PENDING_PAGE, 0)
            pendingPeekKey = it.getString(STATE_PENDING_PEEK)
        }

        setupHome()
        setupSearch()
        setupFolders()
        peekOverlay = PeekOverlay(this, findViewById(R.id.peek_overlay)) { id, info -> pinPeekWidget(id, info) }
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

    override fun onResume() {
        super.onResume()
        applyStatusBar()
        applyLook()
        refreshHome()
    }

    override fun onStop() {
        super.onStop()
        try {
            widgetHost.stopListening()
        } catch (_: Exception) {
        }
        closeSearch()
        folderOverlay.close()
        peekOverlay.close()
        showFavorites()
    }

    override fun onDestroy() {
        super.onDestroy()
        repo.launcherApps.unregisterCallback(packageCallback)
        executor.shutdown()
        searchExecutor.shutdown()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_PENDING_ID, pendingWidgetId)
        outState.putInt(STATE_PENDING_PAGE, pendingPage)
        outState.putString(STATE_PENDING_PEEK, pendingPeekKey)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyStatusBar()
    }

    private fun applyStatusBar() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (prefs.hideStatusBar) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.statusBars())
        } else {
            controller.show(WindowInsetsCompat.Type.statusBars())
        }
    }

    fun currentLook(): Look = look ?: Look.from(prefs)

    /** Home button pressed while we're already in front. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_MAIN) {
            closeSearch()
            folderOverlay.close()
            peekOverlay.close()
            if (!isHome()) goToPage(0, true) else {
                showFavorites()
                appList.smoothScrollToPosition(0)
            }
        }
    }

    // ================================================================ appearance

    private fun applyLook() {
        val l = Look.from(prefs)
        if (l == look) return
        look = l
        Icons.clear()

        clock.setTextColor(l.textColor)
        clock.textSize = 68f * l.scale
        clock.setShadowLayer(8f, 0f, 1f, l.shadowColor)
        date.setTextColor(l.secondaryColor)
        date.textSize = 16f * l.scale
        date.setShadowLayer(6f, 0f, 1f, l.shadowColor)
        emptyHint.setTextColor(l.secondaryColor)
        emptyHint.setShadowLayer(6f, 0f, 1f, l.shadowColor)
        scrubber.textColor = l.textColor
        scrubber.accent = l.accent
        scrubber.shadowColor = l.shadowColor
        homeAdapter.look = l
        searchAdapter.look = l.copy(textColor = Look.POPUP_TEXT)
        widgetPages.forEach {
            it.look = l
            it.rebuild()
        }
        for (i in 0 until dots.childCount) {
            (dots.getChildAt(i).background as GradientDrawable).setColor(l.textColor)
        }
    }

    // ================================================================ home page

    private fun setupHome() {
        homeView = layoutInflater.inflate(R.layout.page_home, null) as HomeGestureLayout
        appList = homeView.findViewById(R.id.app_list)
        scrubber = homeView.findViewById(R.id.scrubber)
        headerView = layoutInflater.inflate(R.layout.home_header, FrameLayout(this), false)
        clock = headerView.findViewById(R.id.clock)
        date = headerView.findViewById(R.id.date)
        suggestionsRow = headerView.findViewById(R.id.suggestions)
        emptyHint = headerView.findViewById(R.id.empty_hint)

        clock.typeface = Fonts.light
        listManager = LinearLayoutManager(this)
        appList.layoutManager = listManager
        appList.setHasFixedSize(true)
        appList.setItemViewCacheSize(24)
        appList.itemAnimator = null
        homeAdapter = AppListAdapter(
            large = true,
            onClick = { app, v -> launch(app, v) },
            onLongClick = { app, v -> showAppMenu(app, v, null) },
            onFolderClick = { row, _ -> folderOverlay.open(row.id, row.name, row.apps) },
            onFolderLongClick = { row, v -> showFolderMenu(row, v) },
        )
        homeAdapter.headerView = headerView
        appList.adapter = homeAdapter
        appList.addOnItemTouchListener(AppSwipeHelper(
            isSwipeable = { pos -> homeAdapter.rows.getOrNull(pos) is Row.App },
            onSwipeRight = { pos -> (homeAdapter.rows.getOrNull(pos) as? Row.App)?.let { showAppWidgets(it.app) } },
            onSwipeLeft = { pager.setCurrentItem(pager.currentItem + 1, true) },
            onPullDown = { if (showingAll) showFavorites() else expandNotifications() },
            onPullUp = { openSearch() },
            isInteractive = { pos ->
                val r = homeAdapter.rows.getOrNull(pos)
                r is Row.App || r is Row.FolderRow
            },
            onTapEmpty = { e -> onHeaderTap(e) },
            onDoubleTapEmpty = { if (prefs.lockOnHomeDoubleTap) LockService.lock(this) },
            onLongPressEmpty = { showHomeMenu() },
        ))
        // Suggested apps are real buttons, so taps on them are handled by the views themselves.

        homeView.canScrollUp = { appList.canScrollVertically(-1) }
        homeView.canScrollDown = { appList.canScrollVertically(1) }
        homeView.onSwipeDown = { if (showingAll) showFavorites() else expandNotifications() }
        homeView.onSwipeUp = { openSearch() }
        homeView.onLongPressEmpty = { showHomeMenu() }
        homeView.onDoubleTapEmpty = { if (prefs.lockOnHomeDoubleTap) LockService.lock(this) }

        scrubber.onLetter = { letter -> showAllAt(letter) }
        scrubber.onDoubleTap = {
            if (prefs.lockOnScrubberDoubleTap) {
                showFavorites()
                LockService.lock(this)
            }
        }
    }

    private fun visibleApps(): List<AppInfo> {
        val hidden = prefs.hidden
        return allApps.filter { it.key !in hidden }
    }

    /** Tap on the header (not on a suggested app): clock → alarms, date → calendar. */
    private fun onHeaderTap(e: MotionEvent) {
        if (hit(clock, e)) {
            safeStart(Intent(AlarmClock.ACTION_SHOW_ALARMS))
        } else if (hit(date, e)) {
            safeStart(Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time")))
        }
    }

    private fun hit(view: View, e: MotionEvent): Boolean {
        if (!view.isShown) return false
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        return e.rawX >= loc[0] && e.rawX <= loc[0] + view.width && e.rawY >= loc[1] && e.rawY <= loc[1] + view.height
    }

    private fun favoriteRows(): List<Row> {
        val l = currentLook()
        val byKey = allApps.associateBy { it.key }
        val folders = prefs.folders().associateBy { it.id }
        val rows = mutableListOf<Row>(Row.HomeHeader)
        prefs.favorites.forEach { entry ->
            if (entry.startsWith(Prefs.FOLDER_PREFIX)) {
                val f = folders[entry.removePrefix(Prefs.FOLDER_PREFIX)] ?: return@forEach
                val apps = f.apps.mapNotNull { byKey[it] }
                rows += Row.FolderRow(f.id, f.name, apps, apps.map { Icons.forApp(it, l) })
            } else {
                byKey[entry]?.let { rows += Row.App(it) }
            }
        }
        return rows
    }

    private fun buildAllRows(): List<Row> {
        val rows = mutableListOf<Row>()
        var last: Char? = null
        for (app in visibleApps()) {
            if (app.section != last) {
                rows += Row.Header(app.section.toString())
                last = app.section
            }
            rows += Row.App(app)
        }
        return rows
    }

    private fun refreshHome() {
        if (allApps.isEmpty()) return
        scrubber.available = visibleApps().map { it.section }.toSet()
        if (showingAll) {
            homeAdapter.submitList(buildAllRows()) { scrollToPendingLetter() }
            emptyHint.visibility = View.GONE
        } else {
            val rows = favoriteRows()
            homeAdapter.submitList(rows)
            emptyHint.visibility = if (rows.size <= 1) View.VISIBLE else View.GONE
        }
        refreshSuggestions()
    }

    private fun showAllAt(letter: Char) {
        pendingLetter = letter
        if (!showingAll) {
            showingAll = true
            suggestionsRow.visibility = View.GONE
            appList.alpha = 0.4f
            appList.animate().alpha(1f).setDuration(160).start()
            refreshHome()
        } else {
            scrollToPendingLetter()
        }
    }

    private fun scrollToPendingLetter() {
        val letter = pendingLetter ?: return
        val pos = homeAdapter.rows.indexOfFirst { it is Row.Header && it.title == letter.toString() }
        if (pos >= 0) listManager.scrollToPositionWithOffset(pos, 0)
    }

    private fun showFavorites() {
        if (!showingAll) return
        showingAll = false
        pendingLetter = null
        refreshHome()
        listManager.scrollToPosition(0)
    }

    // ---------------------------------------------------------------- suggestions

    private fun topUsedApps(limit: Int, exclude: Set<String>): List<AppInfo> {
        val scores = Suggestions.scores(prefs.launchHistory())
        if (scores.isEmpty()) return emptyList()
        return visibleApps()
            .filter { it.key !in exclude && (scores[it.key] ?: 0.0) > 0.05 }
            .sortedByDescending { scores[it.key] ?: 0.0 }
            .take(limit)
    }

    private fun onHomeKeys(): Set<String> {
        val set = prefs.favorites.toMutableSet()
        prefs.folders().forEach { set.addAll(it.apps) }
        return set
    }

    private fun refreshSuggestions() {
        val l = look ?: Look.from(prefs)
        if (!prefs.showSuggestions) {
            suggestionsRow.visibility = View.GONE
            return
        }
        val apps = topUsedApps(4, onHomeKeys())
        if (apps.isEmpty()) {
            suggestionsRow.visibility = View.GONE
            return
        }
        suggestionsRow.removeAllViews()
        apps.forEach { app ->
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, dp(6), 0, dp(6))
                setOnClickListener { launch(app, it) }
                setOnLongClickListener {
                    showAppMenu(app, it, null)
                    true
                }
            }
            if (l.showIcons) {
                cell.addView(ImageView(this).apply { setImageDrawable(Icons.forApp(app, l)) }, LinearLayout.LayoutParams(dp(36), dp(36)))
            }
            cell.addView(TextView(this).apply {
                text = app.label
                typeface = Fonts.regular
                textSize = (if (l.showIcons) 11f else 14f) * l.scale
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                setTextColor(l.secondaryColor)
                setShadowLayer(6f, 0f, 1f, l.shadowColor)
                setPadding(dp(2), dp(4), dp(2), 0)
            })
            suggestionsRow.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        if (suggestionsRow.visibility != View.VISIBLE) {
            suggestionsRow.alpha = 0f
            suggestionsRow.visibility = View.VISIBLE
            suggestionsRow.animate().alpha(1f).setDuration(200).start()
        }
    }

    // ---------------------------------------------------------------- loading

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
        if (prefs.favorites.isEmpty()) prefs.favorites = keys
    }

    // ================================================================ app actions

    private fun launch(app: AppInfo, view: View?) {
        try {
            var bounds: Rect? = null
            var options: Bundle? = null
            if (view != null && view.isAttachedToWindow) {
                val loc = IntArray(2)
                view.getLocationOnScreen(loc)
                bounds = Rect(loc[0], loc[1], loc[0] + view.width, loc[1] + view.height)
                options = ActivityOptions.makeClipRevealAnimation(view, 0, 0, view.width, view.height).toBundle()
            }
            repo.launch(app, bounds, options)
            prefs.recordLaunch(app.key)
        } catch (e: Exception) {
            toast("Couldn't open ${app.label}")
        }
    }

    /** [inFolder] = id of the folder the app was long-pressed in, if any. */
    private fun showAppMenu(app: AppInfo, anchor: View, inFolder: String?) {
        val favorites = prefs.favorites
        val isFav = app.key in favorites
        val items = mutableListOf<StrataPopup.Item>()

        val density = resources.displayMetrics.densityDpi
        repo.shortcutsFor(app).take(4).forEach { s ->
            val icon = try { repo.launcherApps.getShortcutIconDrawable(s, density) } catch (_: Exception) { null }
            items += StrataPopup.Item(s.shortLabel ?: s.longLabel ?: "Shortcut", icon) {
                try {
                    repo.startShortcut(s)
                } catch (_: Exception) {
                    toast("Shortcut unavailable")
                }
            }
        }
        items += StrataPopup.Item("Widgets") { showAppWidgets(app) }
        if (inFolder != null) {
            items += StrataPopup.Item("Move out of folder") { moveOutOfFolder(inFolder, app) }
        } else {
            items += StrataPopup.Item(if (isFav) "Remove from home" else "Add to home") { toggleFavorite(app) }
            items += StrataPopup.Item("Add to folder…") { pickFolderFor(app, anchor) }
            if (isFav && !showingAll) {
                val idx = favorites.indexOf(app.key)
                if (idx > 0) items += StrataPopup.Item("Move up") { moveFavorite(app.key, -1) }
                if (idx < favorites.size - 1) items += StrataPopup.Item("Move down") { moveFavorite(app.key, +1) }
            }
        }
        items += StrataPopup.Item("App info") { try { repo.openAppInfo(app) } catch (_: Exception) { } }
        items += StrataPopup.Item("Hide app") { hideApp(app) }
        items += StrataPopup.Item("Uninstall", destructive = true) {
            safeStart(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.packageName, null)))
        }
        StrataPopup(this).show(anchor, app.label, items)
    }

    private fun toggleFavorite(app: AppInfo) {
        val list = prefs.favorites.toMutableList()
        if (!list.remove(app.key)) {
            list += app.key
            toast("Added ${app.label} to home")
        }
        prefs.favorites = list
        refreshHome()
    }

    private fun moveFavorite(entry: String, delta: Int) {
        val list = prefs.favorites.toMutableList()
        val i = list.indexOf(entry)
        val j = i + delta
        if (i < 0 || j !in list.indices) return
        list[i] = list[j]
        list[j] = entry
        prefs.favorites = list
        refreshHome()
    }

    private fun hideApp(app: AppInfo) {
        prefs.hidden = prefs.hidden + app.key
        prefs.favorites = prefs.favorites - app.key
        val folders = prefs.folders()
        folders.forEach { it.apps.remove(app.key) }
        prefs.saveFolders(folders)
        refreshHome()
        toast("${app.label} hidden · Settings → Hidden apps to undo")
    }

    // ---------------------------------------------------------------- folders

    private fun setupFolders() {
        folderOverlay = FolderOverlay(
            activity = this,
            container = findViewById(R.id.folder_overlay),
            onLaunch = { app, v -> launch(app, v) },
            onAppLongPress = { folderId, app, v -> showAppMenu(app, v, folderId) },
            onRename = { id -> renameFolder(id) },
        )
    }

    private fun pickFolderFor(app: AppInfo, anchor: View) {
        val folders = prefs.folders()
        val items = mutableListOf<StrataPopup.Item>()
        items += StrataPopup.Item("New folder…") { askFolderName("New folder", "") { name -> createFolder(name, app) } }
        folders.forEach { f -> items += StrataPopup.Item(f.name) { addToFolder(f.id, app) } }
        StrataPopup(this).show(anchor, "Add ${app.label} to", items)
    }

    private fun askFolderName(title: String, current: String, onDone: (String) -> Unit) {
        val input = EditText(this).apply {
            setText(current)
            setSelection(current.length)
            hint = "Folder name"
            typeface = Fonts.regular
            setSingleLine()
        }
        val box = FrameLayout(this).apply {
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(input)
        }
        AlertDialog.Builder(this, R.style.Theme_Strata_Dialog)
            .setTitle(title)
            .setView(box)
            .setPositiveButton("OK") { _, _ ->
                val name = input.text.toString().trim().ifEmpty { "Folder" }
                onDone(name)
            }
            .setNegativeButton("Cancel", null)
            .show()
        input.requestFocus()
    }

    private fun createFolder(name: String, app: AppInfo) {
        val folders = prefs.folders()
        folders.forEach { it.apps.remove(app.key) }
        val folder = Folder(UUID.randomUUID().toString().take(8), name, mutableListOf(app.key))
        folders += folder
        prefs.saveFolders(folders)
        val favs = prefs.favorites.toMutableList()
        val entry = Prefs.FOLDER_PREFIX + folder.id
        val idx = favs.indexOf(app.key)
        if (idx >= 0) favs[idx] = entry else favs += entry
        prefs.favorites = favs
        cleanupFolders()
        refreshHome()
    }

    private fun addToFolder(folderId: String, app: AppInfo) {
        val folders = prefs.folders()
        folders.forEach { if (it.id != folderId) it.apps.remove(app.key) }
        folders.firstOrNull { it.id == folderId }?.let { if (app.key !in it.apps) it.apps += app.key }
        prefs.saveFolders(folders)
        prefs.favorites = prefs.favorites - app.key
        cleanupFolders()
        refreshHome()
    }

    private fun moveOutOfFolder(folderId: String, app: AppInfo) {
        val folders = prefs.folders()
        val folder = folders.firstOrNull { it.id == folderId } ?: return
        folder.apps.remove(app.key)
        prefs.saveFolders(folders)
        val favs = prefs.favorites.toMutableList()
        val idx = favs.indexOf(Prefs.FOLDER_PREFIX + folderId)
        if (app.key !in favs) favs.add(if (idx >= 0) idx + 1 else favs.size, app.key)
        prefs.favorites = favs
        cleanupFolders()
        refreshHome()
        reopenFolder(folderId)
    }

    /** Removes empty folders and folder entries that no longer exist. */
    private fun cleanupFolders() {
        val folders = prefs.folders()
        val empty = folders.filter { it.apps.isEmpty() }.map { it.id }.toSet()
        if (empty.isNotEmpty()) prefs.saveFolders(folders.filter { it.id !in empty })
        val ids = prefs.folders().map { it.id }.toSet()
        prefs.favorites = prefs.favorites.filter {
            !it.startsWith(Prefs.FOLDER_PREFIX) || it.removePrefix(Prefs.FOLDER_PREFIX) in ids
        }
    }

    private fun reopenFolder(folderId: String) {
        val folder = prefs.folders().firstOrNull { it.id == folderId }
        if (folder == null) {
            folderOverlay.close()
            return
        }
        val byKey = allApps.associateBy { it.key }
        folderOverlay.update(folder.id, folder.name, folder.apps.mapNotNull { byKey[it] })
    }

    private fun renameFolder(id: String) {
        val folders = prefs.folders()
        val folder = folders.firstOrNull { it.id == id } ?: return
        askFolderName("Rename folder", folder.name) { name ->
            folder.name = name
            prefs.saveFolders(folders)
            refreshHome()
            reopenFolder(id)
        }
    }

    private fun showFolderMenu(row: Row.FolderRow, anchor: View) {
        val entry = Prefs.FOLDER_PREFIX + row.id
        val favs = prefs.favorites
        val idx = favs.indexOf(entry)
        val items = mutableListOf(
            StrataPopup.Item("Open") { folderOverlay.open(row.id, row.name, row.apps) },
            StrataPopup.Item("Rename") { renameFolder(row.id) },
        )
        if (idx > 0) items += StrataPopup.Item("Move up") { moveFavorite(entry, -1) }
        if (idx in 0 until favs.size - 1) items += StrataPopup.Item("Move down") { moveFavorite(entry, +1) }
        items += StrataPopup.Item("Delete folder", destructive = true) {
            // Apps go back onto the home list where the folder was.
            val folders = prefs.folders()
            val folder = folders.firstOrNull { it.id == row.id }
            val list = prefs.favorites.toMutableList()
            val at = list.indexOf(entry)
            list.remove(entry)
            folder?.apps?.filter { it !in list }?.let { list.addAll(if (at >= 0) at else list.size, it) }
            prefs.favorites = list
            prefs.saveFolders(folders.filter { it.id != row.id })
            refreshHome()
        }
        StrataPopup(this).show(anchor, row.name, items)
    }

    // ================================================================ search

    private fun setupSearch() {
        searchOverlay = findViewById(R.id.search_overlay)
        searchInput = findViewById(R.id.search_input)
        val results = findViewById<RecyclerView>(R.id.search_results)
        results.layoutManager = LinearLayoutManager(this)
        results.itemAnimator = null
        results.setItemViewCacheSize(16)
        searchAdapter = AppListAdapter(
            large = false,
            onClick = { app, v ->
                closeSearch()
                launch(app, v)
            },
            onLongClick = { app, v -> showAppMenu(app, v, null) },
            onContactClick = { openContact(it) },
            onContactCall = { hit ->
                closeSearch()
                safeStart(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(hit.number ?: ""))))
            },
        )
        results.adapter = searchAdapter
        results.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) hideKeyboard()
            }
        })

        searchInput.typeface = Fonts.regular
        searchInput.doAfterTextChanged { updateSearch(it?.toString().orEmpty()) }
        searchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                val query = searchInput.text.toString().trim()
                val app = if (query.isEmpty()) null else searchAdapter.firstApp()
                val contact = if (app == null && query.isNotEmpty()) searchAdapter.firstContact() else null
                when {
                    app != null -> {
                        closeSearch()
                        launch(app, null)
                    }
                    contact != null -> openContact(contact)
                    query.isNotEmpty() -> webSearch(query)
                }
                true
            } else {
                false
            }
        }
    }

    private fun hasContactsPermission() =
        checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    private fun updateSearch(raw: String) {
        val query = raw.trim()
        val seq = ++searchSeq
        val base = mutableListOf<Row>()

        if (query.isEmpty()) {
            val used = topUsedApps(6, emptySet())
            if (used.isNotEmpty()) {
                base += Row.Header("Suggested")
                used.forEach { base += Row.App(it) }
            }
            base += Row.Header("All apps")
            visibleApps().forEach { base += Row.App(it) }
            searchAdapter.submitList(base)
            return
        }

        // Quick math, e.g. "15% * 240" or "(12+8)/3"
        SearchEngine.evaluate(query)?.let { v ->
            val result = SearchEngine.format(v)
            base += Row.Action("=  $result   (tap to copy)") {
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("result", result))
                toast("Copied $result")
            }
        }

        // Apps, ranked by match quality, then by how often you use them
        val usage = Suggestions.scores(prefs.launchHistory())
        val apps = visibleApps()
            .map { it to SearchEngine.score(it.label, query) }
            .filter { it.second > 0 }
            .sortedWith(
                compareByDescending<Pair<AppInfo, Int>> { it.second + minOf(15.0, (usage[it.first.key] ?: 0.0) * 3).toInt() }
                    .thenBy { it.first.label.lowercase() }
            )
            .take(12)
            .map { it.first }
        if (apps.isNotEmpty()) {
            base += Row.Header("Apps")
            apps.forEach { base += Row.App(it) }
        }

        val tail = mutableListOf<Row>()
        tail += Row.Header("Web")
        val looksLikeUrl = !query.contains(' ') && query.contains('.') && query.length > 3
        if (looksLikeUrl) {
            tail += Row.Action("Open $query") {
                val url = if (query.startsWith("http")) query else "https://$query"
                closeSearch()
                safeStart(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
        }
        tail += Row.Action("Search “$query” on the web") { webSearch(query) }

        val contactRows = mutableListOf<Row>()
        if (prefs.searchContacts && !hasContactsPermission()) {
            contactRows += Row.Header("Contacts")
            contactRows += Row.Action("Allow contacts in search") {
                contactsPermission.launch(Manifest.permission.READ_CONTACTS)
            }
        }
        searchAdapter.submitList(base + contactRows + tail)

        if (prefs.searchContacts && hasContactsPermission() && query.length >= 2) {
            searchExecutor.execute {
                val hits = SearchEngine.queryContacts(this, query)
                mainHandler.post {
                    if (seq != searchSeq || hits.isEmpty()) return@post
                    val rows = mutableListOf<Row>(Row.Header("Contacts"))
                    hits.forEach { rows += Row.Contact(it) }
                    searchAdapter.submitList(base + rows + tail)
                }
            }
        }
    }

    private fun openContact(hit: ContactHit) {
        closeSearch()
        val uri = ContactsContract.Contacts.getLookupUri(hit.id, hit.lookupKey)
        safeStart(Intent(Intent.ACTION_VIEW, uri))
    }

    fun openSearch() {
        if (searchOverlay.visibility == View.VISIBLE) return
        folderOverlay.close()
        searchInput.setText("")
        updateSearch("")
        searchOverlay.alpha = 0f
        searchOverlay.translationY = dp(24).toFloat()
        searchOverlay.visibility = View.VISIBLE
        searchOverlay.animate().alpha(1f).translationY(0f).setDuration(180).start()
        searchInput.requestFocus()
        searchInput.postDelayed({
            getSystemService(InputMethodManager::class.java)
                .showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT)
        }, 80)
    }

    private fun hideKeyboard() {
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(searchInput.windowToken, 0)
    }

    private fun closeSearch() {
        if (!::searchOverlay.isInitialized || searchOverlay.visibility != View.VISIBLE) return
        hideKeyboard()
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

    // ================================================================ pages & widgets

    private fun setupPager() {
        pager = findViewById(R.id.pager)
        dots = findViewById(R.id.page_dots)

        repeat(WIDGET_PAGES) { widgetPages += WidgetPage(this, it, prefs) }
        // Real page order going rightwards: Home, W4, W3, W2, W1 (then Home again).
        // So swiping right from Home shows widget page 1, then 2, 3, 4, and back to Home.
        val pages = listOf<View>(homeView) + (WIDGET_PAGES - 1 downTo 0).map { widgetPages[it].root }

        pager.adapter = LoopPagesAdapter(pages)
        pager.offscreenPageLimit = 1
        pager.setCurrentItem(START, false)
        // Gentle fade + depth while swiping between pages.
        pager.setPageTransformer { page, position ->
            val p = abs(position).coerceAtMost(1f)
            page.alpha = 1f - p * 0.55f
            val scale = 1f - p * 0.05f
            page.scaleX = scale
            page.scaleY = scale
        }
        (pager.getChildAt(0) as? RecyclerView)?.overScrollMode = View.OVER_SCROLL_NEVER

        repeat(REAL_PAGES) {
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
        updateDots(0)
        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                val real = position % REAL_PAGES
                updateDots(real)
                if (real != 0) showFavorites()
            }
        })
    }

    private fun realPage(): Int = pager.currentItem % REAL_PAGES
    private fun isHome(): Boolean = realPage() == 0

    /** Real index of widget page [i] (0-based). */
    private fun realIndexOfWidgetPage(i: Int): Int = REAL_PAGES - 1 - i

    /** Go to real page [real] (0 = home) by the shortest way round the loop. */
    private fun goToPage(real: Int, smooth: Boolean) {
        val cur = pager.currentItem
        var delta = real - realPage()
        if (delta > REAL_PAGES / 2) delta -= REAL_PAGES
        if (delta < -REAL_PAGES / 2) delta += REAL_PAGES
        pager.setCurrentItem(cur + delta, smooth)
    }

    private fun goToWidgetPage(i: Int) = goToPage(realIndexOfWidgetPage(i), true)

    private fun updateDots(real: Int) {
        for (i in 0 until dots.childCount) {
            dots.getChildAt(i).animate().alpha(if (DOT_ORDER[i] == real) 0.95f else 0.35f).setDuration(150).start()
        }
    }

    private fun askPage(title: String, onPick: (Int) -> Unit) {
        AlertDialog.Builder(this, R.style.Theme_Strata_Dialog)
            .setTitle(title)
            .setItems(Array(WIDGET_PAGES) { "Widget page ${it + 1}" }) { _, which -> onPick(which) }
            .show()
    }

    /** Called by a WidgetPage's "+ Add widget" button. */
    fun startAddWidget(page: Int) {
        WidgetPicker.show(this, widgetManager) { choice -> addChoice(page, choice) }
    }

    /** Swipe right on an app (or "Widgets" in its menu): list its widgets by name; tap one to open it. */
    private fun showAppWidgets(app: AppInfo) {
        val shown = WidgetPicker.show(this, widgetManager, app.packageName, app.label) { choice ->
            if (choice is WidgetChoice.System) peekWidget(choice.info)
        }
        if (!shown) toast("${app.label} has no widgets")
    }

    private fun peekKey(info: AppWidgetProviderInfo) =
        info.provider.flattenToString() + "#" + info.profile.hashCode()

    /** Opens the widget live in a pop-up. It's bound once and reused, so it opens instantly next time. */
    private fun peekWidget(info: AppWidgetProviderInfo) {
        val key = peekKey(info)
        val existing = prefs.peekWidgetId(key)
        if (existing != -1 && widgetManager.getAppWidgetInfo(existing)?.provider == info.provider) {
            peekOverlay.show(existing, info)
            return
        }
        pendingPeekKey = key
        bindAndAdd(0, info)
    }

    /** "Keep on a widget page" from the pop-up: move that same widget onto a page. */
    private fun pinPeekWidget(id: Int, info: AppWidgetProviderInfo) {
        askPage("Keep on which page?") { page ->
            prefs.removePeekWidget(peekKey(info))
            widgetPages[page].addSystemWidget(id)
            goToWidgetPage(page)
        }
    }

    private fun addChoice(page: Int, choice: WidgetChoice) {
        when (choice) {
            is WidgetChoice.Builtin -> {
                val entry = WidgetEntry(prefs.nextCustomWidgetId(), StrataWidgets.defaultHeightDp(choice.type), choice.type)
                widgetPages[page].addEntry(entry)
                goToWidgetPage(page)
            }
            is WidgetChoice.System -> bindAndAdd(page, choice.info)
        }
    }

    private fun bindAndAdd(page: Int, provider: AppWidgetProviderInfo) {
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
            // Android asks once: "Allow Strata to create widgets?"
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
        val peek = pendingPeekKey
        pendingPeekKey = null
        if (peek != null) {
            prefs.setPeekWidgetId(peek, id)
            widgetManager.getAppWidgetInfo(id)?.let { peekOverlay.show(id, it) }
            return
        }
        widgetPages[pendingPage].addSystemWidget(id)
        goToWidgetPage(pendingPage)
    }

    private fun cancelPendingWidget() {
        if (pendingWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            widgetHost.deleteAppWidgetId(pendingWidgetId)
        }
        pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
        pendingPeekKey = null
    }

    fun moveWidgetToPage(entry: WidgetEntry, page: Int) {
        widgetPages[page].addEntry(entry)
        goToWidgetPage(page)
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

    // ================================================================ menus & settings

    private fun showHomeMenu() {
        StrataPopup(this).show(appList, "Strata", listOf(
            StrataPopup.Item("Launcher settings") { openSettings() },
            StrataPopup.Item("Add widget…") { askPage("Add widget to") { startAddWidget(it) } },
            StrataPopup.Item("Search") { openSearch() },
            StrataPopup.Item("Lock screen") { LockService.lock(this) },
            StrataPopup.Item("Wallpaper") {
                safeStart(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Wallpaper"))
            },
        ))
    }

    private fun openSettings() {
        safeStart(Intent(this, SettingsActivity::class.java))
    }

    // ================================================================ system glue

    private fun setupInsets() {
        val root = findViewById<View>(R.id.root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())

            appList.setPadding(dp(28), bars.top + dp(36), 0, bars.bottom + dp(24))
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
                    peekOverlay.isOpen -> peekOverlay.close()
                    folderOverlay.isOpen -> folderOverlay.close()
                    searchOverlay.visibility == View.VISIBLE -> closeSearch()
                    showingAll -> showFavorites()
                    !isHome() -> goToPage(0, true)
                }
            }
        })
    }

    @android.annotation.SuppressLint("WrongConstant", "PrivateApi")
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

    /**
     * Endless ViewPager2 adapter: the five real pages repeat, so you can keep swiping in a loop.
     * Each real page is a single view that moves into whichever holder is showing it.
     */
    private class LoopPagesAdapter(private val pages: List<View>) :
        RecyclerView.Adapter<LoopPagesAdapter.Holder>() {

        class Holder(val frame: FrameLayout) : RecyclerView.ViewHolder(frame) {
            var real = 0
        }

        override fun getItemCount() = pages.size * LOOP
        override fun getItemViewType(position: Int) = position % pages.size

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
            holder.real = position % pages.size
            attach(holder)
        }

        override fun onViewAttachedToWindow(holder: Holder) {
            super.onViewAttachedToWindow(holder)
            attach(holder)
        }

        private fun attach(holder: Holder) {
            val page = pages[holder.real]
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
