package com.example.openlauncher

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.os.UserHandle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.MarginLayoutParams
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs

class LauncherActivity : AppCompatActivity() {

    private sealed class Mode {
        data object Home : Mode()
        data class Section(val key: String) : Mode()
        data object Settings : Mode()
        data object Search : Mode()
    }

    private lateinit var roleHelper: LauncherRoleHelper
    private lateinit var appRepository: AppRepository
    private lateinit var favoritesStore: FavoritesStore

    private lateinit var activeDimOverlay: View
    private lateinit var mainList: RecyclerView
    private lateinit var mainLayoutManager: LinearLayoutManager
    private lateinit var mainAdapter: LauncherListAdapter

    private lateinit var focusedSectionOverlay: View
    private lateinit var focusedSectionTitle: TextView
    private lateinit var focusedSectionList: RecyclerView
    private lateinit var focusedAdapter: LauncherListAdapter

    private lateinit var searchOverlay: View
    private lateinit var searchInput: EditText
    private lateinit var searchClearButton: ImageButton
    private lateinit var searchEmptyText: TextView
    private lateinit var searchList: RecyclerView
    private lateinit var searchAdapter: LauncherListAdapter

    private lateinit var waveAlphabetView: WaveAlphabetView
    private lateinit var letterSearchFab: ImageButton

    private val backgroundExecutor = Executors.newSingleThreadExecutor()
    private var launcherAppsService: LauncherApps? = null

    private var allApps: List<AppEntry> = emptyList()
    private var appsBySection: Map<String, List<AppEntry>> = emptyMap()
    private var currentMode: Mode = Mode.Home
    private var roleRequestLaunchedAtMs: Long = 0L

    private var insetLeft = 0
    private var insetTop = 0
    private var insetRight = 0
    private var insetBottom = 0

    private val requestRoleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val elapsedMs = SystemClock.elapsedRealtime() - roleRequestLaunchedAtMs
        refreshUiForCurrentMode()
        if (result.resultCode != RESULT_OK &&
            !roleHelper.isDefaultHomeLauncher() &&
            elapsedMs < 400L
        ) {
            openHomeSettings()
        }
    }

    private val packageCallback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String?, user: UserHandle?) = reloadAppsAsync()
        override fun onPackageAdded(packageName: String?, user: UserHandle?) = reloadAppsAsync()
        override fun onPackageChanged(packageName: String?, user: UserHandle?) = reloadAppsAsync()
        override fun onPackagesAvailable(
            packageNames: Array<out String>?,
            user: UserHandle?,
            replacing: Boolean
        ) = reloadAppsAsync()

        override fun onPackagesUnavailable(
            packageNames: Array<out String>?,
            user: UserHandle?,
            replacing: Boolean
        ) = reloadAppsAsync()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_launcher)

        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        roleHelper = LauncherRoleHelper(this)
        appRepository = AppRepository(this)
        favoritesStore = FavoritesStore(this)

        activeDimOverlay = findViewById(R.id.activeDimOverlay)
        mainList = findViewById(R.id.mainList)
        focusedSectionOverlay = findViewById(R.id.focusedSectionOverlay)
        focusedSectionTitle = findViewById(R.id.focusedSectionTitle)
        focusedSectionList = findViewById(R.id.focusedSectionList)
        searchOverlay = findViewById(R.id.searchOverlay)
        searchInput = findViewById(R.id.searchInput)
        searchClearButton = findViewById(R.id.searchClearButton)
        searchEmptyText = findViewById(R.id.searchEmptyText)
        searchList = findViewById(R.id.searchList)
        waveAlphabetView = findViewById(R.id.waveAlphabetView)
        letterSearchFab = findViewById(R.id.letterSearchFab)

        setupLists()
        setupSearchControls()
        setupSwipeUpToSearch()
        setupWaveRail()
        applySystemBarInsets()
        setupBackHandling()

        focusedSectionOverlay.setOnClickListener {
            showHomeMode()
        }
        letterSearchFab.setOnClickListener {
            showSearchMode()
        }

        launcherAppsService = getSystemService(LauncherApps::class.java)
        try {
            launcherAppsService?.registerCallback(packageCallback)
        } catch (_: Exception) {
            // Safe fallback if callback registration is unavailable.
        }

        reloadAppsAsync()
    }

    override fun onResume() {
        super.onResume()
        if (allApps.isNotEmpty()) {
            refreshUiForCurrentMode()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        showHomeMode()
    }

    override fun onDestroy() {
        try {
            launcherAppsService?.unregisterCallback(packageCallback)
        } catch (_: Exception) {
            // Ignore unregister issues during teardown.
        }
        backgroundExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun setupLists() {
        mainLayoutManager = LinearLayoutManager(this)
        mainAdapter = LauncherListAdapter(
            onAppClick = ::handleAppClick,
            onAppLongClick = ::handleAppLongClick,
            onSettingClick = ::handleSettingClick
        )
        mainList.layoutManager = mainLayoutManager
        mainList.adapter = mainAdapter

        focusedAdapter = LauncherListAdapter(
            onAppClick = ::handleAppClick,
            onAppLongClick = ::handleAppLongClick,
            onSettingClick = ::handleSettingClick
        )
        focusedSectionList.layoutManager = LinearLayoutManager(this)
        focusedSectionList.adapter = focusedAdapter

        searchAdapter = LauncherListAdapter(
            onAppClick = ::handleAppClick,
            onAppLongClick = ::handleAppLongClick,
            onSettingClick = ::handleSettingClick
        )
        searchList.layoutManager = LinearLayoutManager(this)
        searchList.adapter = searchAdapter
    }

    private fun setupSearchControls() {
        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val query = s?.toString().orEmpty()
                searchClearButton.visibility = if (query.isNotEmpty()) View.VISIBLE else View.GONE
                bindSearchResults(query)
            }
        })

        searchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                val matches = AppSearchFilter.filter(allApps, searchInput.text?.toString().orEmpty())
                if (matches.size == 1) {
                    handleAppClick(matches.first(), searchInput)
                    return@setOnEditorActionListener true
                }
                hideKeyboard()
                true
            } else {
                false
            }
        }

        searchClearButton.setOnClickListener {
            searchInput.text?.clear()
        }

        searchList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    hideKeyboard()
                }
            }
        })
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupSwipeUpToSearch() {
        val swipeThresholdPx = dpToPx(64).toFloat()
        var downX = 0f
        var downY = 0f
        var wasAtBottomOnDown = false
        var triggeredSearch = false

        mainList.setOnTouchListener { _, event ->
            if (currentMode != Mode.Home) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    wasAtBottomOnDown = !mainList.canScrollVertically(1)
                    triggeredSearch = false
                }

                MotionEvent.ACTION_MOVE -> {
                    if (wasAtBottomOnDown && !triggeredSearch) {
                        val dx = event.x - downX
                        val dy = event.y - downY
                        if (dy < -swipeThresholdPx && abs(dy) > abs(dx) * 1.35f) {
                            triggeredSearch = true
                            showSearchMode()
                            return@setOnTouchListener true
                        }
                    }
                }
            }
            false
        }
    }

    private fun setupWaveRail() {
        waveAlphabetView.listener = object : WaveAlphabetView.Listener {
            override fun onScrubStart() {
                hideKeyboard()
                animateDim(visible = true)
            }

            override fun onItemSelected(item: WaveAlphabetView.RailItem) {
                when (item) {
                    WaveAlphabetView.RailItem.Favorites -> showHomeMode(keepDim = true)
                    WaveAlphabetView.RailItem.Settings -> showSettingsMode()
                    is WaveAlphabetView.RailItem.Section -> showSectionMode(item.key)
                }
            }

            override fun onScrubEnd(finalItem: WaveAlphabetView.RailItem?) {
                if (finalItem == WaveAlphabetView.RailItem.Favorites || finalItem == null) {
                    animateDim(visible = false)
                }
            }
        }
    }

    private fun applySystemBarInsets() {
        val root = findViewById<View>(R.id.launcherRoot)
        val baseMainBottom = mainList.paddingBottom
        val baseSearchListBottom = searchList.paddingBottom
        val fabParams = letterSearchFab.layoutParams as MarginLayoutParams
        val baseFabMarginEnd = fabParams.marginEnd
        val baseFabMarginBottom = fabParams.bottomMargin

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, windowInsets ->
            val systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime())
            insetLeft = systemBars.left
            insetTop = systemBars.top
            insetRight = systemBars.right
            insetBottom = systemBars.bottom

            mainList.setPadding(
                insetLeft,
                insetTop,
                insetRight,
                baseMainBottom + insetBottom
            )
            updateFocusedOverlayPadding()
            searchOverlay.setPadding(
                insetLeft,
                insetTop,
                dpToPx(56) + insetRight,
                0
            )
            searchList.setPadding(
                0,
                0,
                0,
                baseSearchListBottom + maxOf(insetBottom, ime.bottom)
            )
            waveAlphabetView.setPadding(
                0,
                insetTop,
                insetRight,
                insetBottom
            )
            (letterSearchFab.layoutParams as MarginLayoutParams).apply {
                marginEnd = baseFabMarginEnd + insetRight
                bottomMargin = baseFabMarginBottom + insetBottom
            }
            letterSearchFab.requestLayout()
            WindowInsetsCompat.CONSUMED
        }
    }

    private fun updateFocusedOverlayPadding() {
        val trailingPadding = if (currentMode is Mode.Settings) dpToPx(56) else dpToPx(124)
        focusedSectionOverlay.setPadding(
            insetLeft,
            insetTop + dpToPx(24),
            trailingPadding + insetRight,
            insetBottom + dpToPx(24)
        )
    }

    private fun setupBackHandling() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (currentMode != Mode.Home) {
                        showHomeMode()
                        return
                    }
                    val firstVisible = mainLayoutManager.findFirstVisibleItemPosition()
                    if (firstVisible > 0) {
                        mainList.smoothScrollToPosition(0)
                        return
                    }
                    if (!roleHelper.isDefaultHomeLauncher()) {
                        finish()
                    }
                }
            }
        )
    }

    private fun reloadAppsAsync() {
        backgroundExecutor.execute {
            val loaded = appRepository.loadInstalledApps()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                allApps = loaded
                val grouped = LinkedHashMap<String, MutableList<AppEntry>>()
                for (app in allApps) {
                    grouped.getOrPut(app.sectionKey) { mutableListOf() }.add(app)
                }
                appsBySection = grouped
                waveAlphabetView.setSections(grouped.keys.toList())
                refreshUiForCurrentMode()
            }
        }
    }

    private fun refreshUiForCurrentMode() {
        bindHomeFavorites()
        when (val mode = currentMode) {
            Mode.Home -> waveAlphabetView.setHighlightedItem(WaveAlphabetView.RailItem.Favorites)
            is Mode.Section -> {
                if (appsBySection.containsKey(mode.key)) {
                    bindFocusedSection(mode.key)
                } else {
                    showHomeMode()
                }
            }

            Mode.Settings -> bindSettingsSection()
            Mode.Search -> bindSearchResults(searchInput.text?.toString().orEmpty())
        }
    }

    private fun bindHomeFavorites() {
        val favoriteKeys = favoritesStore.getFavoriteKeys(allApps)
        val appsByKey = allApps.associateBy { it.componentKey }
        val favoriteApps = favoriteKeys.mapNotNull { appsByKey[it] }

        val items = mutableListOf<LauncherListItem>()
        items.add(LauncherListItem.ClockHeader(formatCurrentDate()))
        if (favoriteApps.isEmpty()) {
            items.add(LauncherListItem.HintRow(getString(R.string.favorites_empty_hint)))
        } else {
            for (fav in favoriteApps) {
                items.add(
                    LauncherListItem.AppRow(
                        app = fav,
                        inFavoritesSection = true,
                        railItem = WaveAlphabetView.RailItem.Favorites
                    )
                )
            }
        }
        mainAdapter.submitItems(items)
    }

    private fun bindFocusedSection(sectionKey: String) {
        focusedSectionTitle.text = sectionKey
        val apps = appsBySection[sectionKey].orEmpty()
        val railItem = WaveAlphabetView.RailItem.Section(sectionKey)
        focusedAdapter.submitItems(
            apps.map { app ->
                LauncherListItem.AppRow(
                    app = app,
                    inFavoritesSection = false,
                    railItem = railItem
                )
            }
        )
    }

    private fun bindSettingsSection() {
        focusedSectionTitle.text = getString(R.string.section_settings)
        val isDefault = roleHelper.isDefaultHomeLauncher()
        focusedAdapter.submitItems(
            listOf(
                LauncherListItem.SettingRow(
                    action = SettingAction.SEARCH_APPS,
                    title = getString(R.string.setting_search_apps_title),
                    subtitle = getString(R.string.setting_search_apps_subtitle),
                    iconRes = R.drawable.ic_search
                ),
                LauncherListItem.SettingRow(
                    action = SettingAction.SET_DEFAULT,
                    title = getString(R.string.setting_set_default_title),
                    subtitle = getString(
                        if (isDefault) {
                            R.string.setting_set_default_subtitle_active
                        } else {
                            R.string.setting_set_default_subtitle_inactive
                        }
                    ),
                    iconRes = R.drawable.ic_home
                ),
                LauncherListItem.SettingRow(
                    action = SettingAction.EXIT_TO_DEFAULT,
                    title = getString(R.string.setting_exit_default_title),
                    subtitle = getString(
                        if (isDefault) {
                            R.string.setting_exit_default_subtitle_active
                        } else {
                            R.string.setting_exit_default_subtitle_preview
                        }
                    ),
                    iconRes = R.drawable.ic_exit
                ),
                LauncherListItem.SettingRow(
                    action = SettingAction.SYSTEM_SETTINGS,
                    title = getString(R.string.setting_system_settings_title),
                    subtitle = getString(R.string.setting_system_settings_subtitle),
                    iconRes = R.drawable.ic_settings
                )
            )
        )
    }

    private fun bindSearchResults(query: String) {
        val filtered = AppSearchFilter.filter(allApps, query)
        if (filtered.isEmpty()) {
            searchEmptyText.visibility = View.VISIBLE
            searchAdapter.submitItems(emptyList())
            return
        }
        searchEmptyText.visibility = View.GONE
        val items = mutableListOf<LauncherListItem>()
        if (query.isBlank()) {
            var lastSection: String? = null
            for (app in filtered) {
                val railItem = WaveAlphabetView.RailItem.Section(app.sectionKey)
                if (app.sectionKey != lastSection) {
                    items.add(
                        LauncherListItem.SectionHeader(
                            title = app.sectionKey,
                            railItem = railItem,
                            extraTopSpace = false
                        )
                    )
                    lastSection = app.sectionKey
                }
                items.add(
                    LauncherListItem.AppRow(
                        app = app,
                        inFavoritesSection = false,
                        railItem = railItem
                    )
                )
            }
        } else {
            for (app in filtered) {
                items.add(
                    LauncherListItem.AppRow(
                        app = app,
                        inFavoritesSection = false,
                        railItem = WaveAlphabetView.RailItem.Section(app.sectionKey)
                    )
                )
            }
        }
        searchAdapter.submitItems(items)
    }

    private fun showHomeMode(keepDim: Boolean = false) {
        currentMode = Mode.Home
        hideKeyboard()
        fadeOutOverlay(focusedSectionOverlay)
        fadeOutOverlay(searchOverlay)
        setLetterSearchFabVisible(false)

        mainList.animate().cancel()
        mainList.animate()
            .alpha(1f)
            .setDuration(140L)
            .start()
        mainLayoutManager.scrollToPositionWithOffset(0, 0)

        waveAlphabetView.setHighlightedItem(WaveAlphabetView.RailItem.Favorites)
        if (!keepDim) {
            animateDim(visible = false)
        }
    }

    private fun showSectionMode(sectionKey: String) {
        currentMode = Mode.Section(sectionKey)
        hideKeyboard()
        fadeOutOverlay(searchOverlay)
        updateFocusedOverlayPadding()
        bindFocusedSection(sectionKey)
        showOverlay(focusedSectionOverlay)
        setLetterSearchFabVisible(true)
        hideMainList()
        animateDim(visible = true)
    }

    private fun showSettingsMode() {
        currentMode = Mode.Settings
        hideKeyboard()
        fadeOutOverlay(searchOverlay)
        updateFocusedOverlayPadding()
        bindSettingsSection()
        showOverlay(focusedSectionOverlay)
        setLetterSearchFabVisible(false)
        hideMainList()
        animateDim(visible = true)
    }

    private fun showSearchMode() {
        currentMode = Mode.Search
        fadeOutOverlay(focusedSectionOverlay)
        setLetterSearchFabVisible(false)
        searchInput.text?.clear()
        bindSearchResults("")
        showOverlay(searchOverlay)
        hideMainList()
        animateDim(visible = true)

        searchInput.requestFocus()
        searchInput.post {
            val imm = getSystemService(InputMethodManager::class.java)
            imm?.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun setLetterSearchFabVisible(visible: Boolean) {
        letterSearchFab.animate().cancel()
        if (visible) {
            val wasVisible = letterSearchFab.visibility == View.VISIBLE
            letterSearchFab.visibility = View.VISIBLE
            if (!wasVisible) {
                letterSearchFab.alpha = 0f
                letterSearchFab.scaleX = 0.7f
                letterSearchFab.scaleY = 0.7f
            }
            letterSearchFab.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(150L)
                .withEndAction(null)
                .start()
        } else if (letterSearchFab.visibility == View.VISIBLE) {
            letterSearchFab.animate()
                .alpha(0f)
                .scaleX(0.7f)
                .scaleY(0.7f)
                .setDuration(120L)
                .withEndAction {
                    letterSearchFab.visibility = View.GONE
                }
                .start()
        }
    }

    private fun showOverlay(overlay: View) {
        val wasVisible = overlay.visibility == View.VISIBLE
        overlay.animate().cancel()
        overlay.visibility = View.VISIBLE
        if (!wasVisible) {
            overlay.alpha = 0f
        }
        overlay.animate()
            .alpha(1f)
            .setDuration(140L)
            .withEndAction(null)
            .start()
    }

    private fun fadeOutOverlay(overlay: View) {
        if (overlay.visibility == View.VISIBLE) {
            overlay.animate().cancel()
            overlay.animate()
                .alpha(0f)
                .setDuration(130L)
                .withEndAction {
                    overlay.visibility = View.GONE
                }
                .start()
        }
    }

    private fun hideMainList() {
        mainList.animate().cancel()
        mainList.animate()
            .alpha(0f)
            .setDuration(110L)
            .start()
    }

    private fun animateDim(visible: Boolean) {
        val targetAlpha = if (visible) 1f else 0f
        activeDimOverlay.animate().cancel()
        activeDimOverlay.animate()
            .alpha(targetAlpha)
            .setDuration(180L)
            .start()
    }

    private fun hideKeyboard() {
        val imm = getSystemService(InputMethodManager::class.java)
        imm?.hideSoftInputFromWindow(searchInput.windowToken, 0)
        searchInput.clearFocus()
    }

    private fun handleAppClick(app: AppEntry, iconView: View) {
        hideKeyboard()
        val bounds = Rect()
        iconView.getGlobalVisibleRect(bounds)
        val launched = appRepository.launchApp(app, bounds)
        if (!launched) {
            Toast.makeText(
                this,
                getString(R.string.toast_launch_failed, app.label),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        if (currentMode != Mode.Home) {
            showHomeMode()
        }
    }

    private fun handleAppLongClick(app: AppEntry, inFavoritesSection: Boolean, anchor: View) {
        hideKeyboard()
        anchor.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)

        val dialog = BottomSheetDialog(this, R.style.Theme_OpenLauncher_BottomSheet)
        val sheetView = LayoutInflater.from(this)
            .inflate(R.layout.bottom_sheet_app_actions, null, false)

        val container = sheetView.findViewById<View>(R.id.sheetContainer)
        container.setPadding(
            container.paddingLeft,
            container.paddingTop,
            container.paddingRight,
            container.paddingBottom + insetBottom
        )

        val isFav = favoritesStore.isFavorite(app.componentKey, allApps)
        sheetView.findViewById<ImageView>(R.id.sheetAppIcon).setImageDrawable(app.icon)
        sheetView.findViewById<TextView>(R.id.sheetAppName).text = app.label
        sheetView.findViewById<TextView>(R.id.sheetAppSubtitle).text = if (isFav) {
            getString(R.string.sheet_subtitle_favorite)
        } else {
            app.packageName
        }

        val actionsContainer = sheetView.findViewById<LinearLayout>(R.id.sheetActionsContainer)

        addSheetAction(
            parent = actionsContainer,
            iconRes = if (isFav) R.drawable.ic_star else R.drawable.ic_star_outline,
            labelRes = if (isFav) R.string.menu_remove_favorite else R.string.menu_add_favorite
        ) {
            dialog.dismiss()
            val added = favoritesStore.toggleFavorite(app.componentKey, allApps)
            refreshUiForCurrentMode()
            Toast.makeText(
                this,
                getString(
                    if (added) R.string.toast_added_favorite else R.string.toast_removed_favorite,
                    app.label
                ),
                Toast.LENGTH_SHORT
            ).show()
        }

        if (isFav) {
            val favKeys = favoritesStore.getFavoriteKeys(allApps)
            val idx = favKeys.indexOf(app.componentKey)
            if (idx > 0) {
                addSheetAction(
                    parent = actionsContainer,
                    iconRes = R.drawable.ic_arrow_up,
                    labelRes = R.string.menu_move_up
                ) {
                    dialog.dismiss()
                    if (favoritesStore.moveFavorite(app.componentKey, -1, allApps)) {
                        refreshUiForCurrentMode()
                    }
                }
            }
            if (idx in 0 until favKeys.lastIndex) {
                addSheetAction(
                    parent = actionsContainer,
                    iconRes = R.drawable.ic_arrow_down,
                    labelRes = R.string.menu_move_down
                ) {
                    dialog.dismiss()
                    if (favoritesStore.moveFavorite(app.componentKey, 1, allApps)) {
                        refreshUiForCurrentMode()
                    }
                }
            }
        }

        addSheetAction(
            parent = actionsContainer,
            iconRes = R.drawable.ic_info,
            labelRes = R.string.menu_app_info
        ) {
            dialog.dismiss()
            appRepository.openAppInfo(app)
        }

        if (appRepository.isUninstallable(app)) {
            addSheetAction(
                parent = actionsContainer,
                iconRes = R.drawable.ic_delete,
                labelRes = R.string.menu_uninstall,
                isDanger = true
            ) {
                dialog.dismiss()
                appRepository.uninstallApp(app)
            }
        }

        dialog.setContentView(sheetView)
        dialog.show()
    }

    private fun addSheetAction(
        parent: LinearLayout,
        @DrawableRes iconRes: Int,
        @StringRes labelRes: Int,
        isDanger: Boolean = false,
        onClick: () -> Unit
    ) {
        val row = LayoutInflater.from(this).inflate(R.layout.item_sheet_action, parent, false)
        val icon = row.findViewById<ImageView>(R.id.sheetActionIcon)
        val label = row.findViewById<TextView>(R.id.sheetActionLabel)
        icon.setImageResource(iconRes)
        label.setText(labelRes)
        if (isDanger) {
            label.setTextColor(ContextCompat.getColor(this, R.color.launcher_danger))
        }
        row.setOnClickListener { onClick() }
        parent.addView(row)
    }

    private fun handleSettingClick(action: SettingAction) {
        when (action) {
            SettingAction.SEARCH_APPS -> showSearchMode()
            SettingAction.SET_DEFAULT -> requestDefaultLauncher()
            SettingAction.EXIT_TO_DEFAULT -> exitToSystemDefaultLauncher()
            SettingAction.SYSTEM_SETTINGS -> openSystemSettings()
        }
    }

    private fun requestDefaultLauncher() {
        val roleIntent = roleHelper.createRequestDefaultHomeIntent()
        if (roleIntent != null) {
            roleRequestLaunchedAtMs = SystemClock.elapsedRealtime()
            requestRoleLauncher.launch(roleIntent)
            return
        }
        openHomeSettings()
    }

    private fun exitToSystemDefaultLauncher() {
        if (roleHelper.isDefaultHomeLauncher()) {
            openHomeSettings()
        } else {
            startActivity(roleHelper.createDefaultHomeLaunchIntent())
            finish()
        }
    }

    private fun openHomeSettings() {
        for (intent in roleHelper.homeSettingsCandidateIntents()) {
            try {
                startActivity(intent)
                return
            } catch (_: ActivityNotFoundException) {
                // Try next fallback settings screen.
            }
        }
        Toast.makeText(
            this,
            R.string.launcher_settings_unavailable,
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun openSystemSettings() {
        try {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                this,
                R.string.launcher_settings_unavailable,
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun formatCurrentDate(): String {
        val formatter = SimpleDateFormat("EEE, d MMM", Locale.getDefault())
        return formatter.format(Date())
    }

    private fun dpToPx(dp: Int): Int = (dp * resources.displayMetrics.density).toInt()
}
