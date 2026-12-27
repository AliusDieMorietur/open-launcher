package com.example.openlauncher

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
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
import android.view.animation.PathInterpolator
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
import java.util.concurrent.Executors
import kotlin.math.abs

class LauncherActivity : AppCompatActivity() {

    private sealed class Mode {
        data object Home : Mode()
        data class Section(val key: String) : Mode()
        data object Settings : Mode()
        data object Search : Mode()
        data object ChooseFavorites : Mode()
        data object Appearance : Mode()
    }

    private lateinit var roleHelper: LauncherRoleHelper
    private lateinit var appRepository: AppRepository
    private lateinit var favoritesStore: FavoritesStore
    private lateinit var appearanceStore: AppearanceStore
    private lateinit var backgroundImageStore: BackgroundImageStore

    private lateinit var launcherRoot: View
    private lateinit var homeBackgroundImage: ImageView
    private lateinit var homeImageScrim: View
    private lateinit var contourBackgroundView: ContourBackgroundView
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
    private lateinit var chooseFavoritesOverlay: View
    private lateinit var favoritesPickerController: FavoritesPickerController
    private lateinit var appearanceOverlay: View
    private lateinit var appearanceController: AppearanceController

    private val easeOutCurve = PathInterpolator(0.22f, 1f, 0.36f, 1f)
    private val backgroundExecutor = Executors.newSingleThreadExecutor()
    private var launcherAppsService: LauncherApps? = null

    private var allApps: List<AppEntry> = emptyList()
    private var appsBySection: Map<String, List<AppEntry>> = emptyMap()
    private var appearance: AppearanceConfig = AppearanceConfig()
    private var backgroundBitmap: Bitmap? = null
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

    private val pickBackgroundImageLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        backgroundExecutor.execute {
            val bitmap = backgroundImageStore.importFromUri(uri)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (bitmap == null) {
                    Toast.makeText(
                        this,
                        R.string.appearance_image_load_failed,
                        Toast.LENGTH_SHORT
                    ).show()
                    return@runOnUiThread
                }
                backgroundBitmap = bitmap
                val updated = appearance.copy(hasBackgroundImage = true)
                applyAppearance(updated)
                appearanceController.updateBackgroundBitmap(bitmap, updated)
            }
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

    private val timeTickReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (currentMode == Mode.Home && allApps.isNotEmpty()) {
                bindHomeFavorites()
            }
        }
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
        appearanceStore = AppearanceStore(this)
        backgroundImageStore = BackgroundImageStore(this)
        appearance = appearanceStore.load().copy(
            hasBackgroundImage = backgroundImageStore.hasImage()
        )

        launcherRoot = findViewById(R.id.launcherRoot)
        homeBackgroundImage = findViewById(R.id.homeBackgroundImage)
        homeImageScrim = findViewById(R.id.homeImageScrim)
        contourBackgroundView = findViewById(R.id.contourBackgroundView)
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
        chooseFavoritesOverlay = findViewById(R.id.chooseFavoritesOverlay)
        appearanceOverlay = findViewById(R.id.appearanceOverlay)

        favoritesPickerController = FavoritesPickerController(
            overlayRoot = chooseFavoritesOverlay,
            onApply = { selectedKeys ->
                favoritesStore.setFavoriteKeys(selectedKeys)
                Toast.makeText(this, R.string.favorites_picker_saved, Toast.LENGTH_SHORT).show()
                showHomeMode()
                bindHomeFavorites()
            },
            onCancel = {
                showHomeMode()
            }
        )

        appearanceController = AppearanceController(
            overlayRoot = appearanceOverlay,
            onConfigChanged = { updated ->
                appearanceStore.save(updated)
                applyAppearance(updated)
            },
            onPickImage = {
                pickBackgroundImageLauncher.launch("image/*")
            },
            onClearImage = {
                backgroundImageStore.clear()
                backgroundBitmap = null
                val updated = appearance.copy(hasBackgroundImage = false)
                applyAppearance(updated)
                appearanceController.updateBackgroundBitmap(null, updated)
            },
            onClose = {
                showHomeMode()
            }
        )

        setupLists()
        setupSearchControls()
        setupSwipeUpToSearch()
        setupWaveRail()
        applySystemBarInsets()
        setupBackHandling()
        applyAppearance(appearance)
        loadBackgroundImageAsync()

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

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
        }
        ContextCompat.registerReceiver(
            this,
            timeTickReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onStop() {
        try {
            unregisterReceiver(timeTickReceiver)
        } catch (_: Exception) {
            // Ignore if not registered.
        }
        super.onStop()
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
            if (!searchInput.text.isNullOrEmpty()) {
                searchInput.text?.clear()
            } else {
                showHomeMode()
            }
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
            }

            override fun onItemSelected(item: WaveAlphabetView.RailItem) {
                when (item) {
                    WaveAlphabetView.RailItem.Favorites -> showHomeMode()
                    WaveAlphabetView.RailItem.Settings -> showSettingsMode()
                    is WaveAlphabetView.RailItem.Section -> showSectionMode(item.key)
                }
            }

            override fun onScrubEnd(finalItem: WaveAlphabetView.RailItem?) = Unit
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
            favoritesPickerController.updateInsets(
                left = insetLeft,
                top = insetTop,
                right = insetRight,
                bottom = insetBottom,
                imeBottom = ime.bottom
            )
            appearanceController.updateInsets(
                left = insetLeft,
                top = insetTop,
                right = insetRight,
                bottom = insetBottom
            )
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
            Mode.ChooseFavorites, Mode.Appearance -> Unit
        }
    }

    private fun bindHomeFavorites() {
        val favoriteKeys = favoritesStore.getFavoriteKeys(allApps)
        val appsByKey = allApps.associateBy { it.componentKey }
        val favoriteApps = favoriteKeys.mapNotNull { appsByKey[it] }

        val items = mutableListOf<LauncherListItem>()
        items.add(LauncherListItem.ClockHeader(getBatteryPercent()))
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
        focusedAdapter.submitItems(
            listOf(
                LauncherListItem.SettingRow(
                    action = SettingAction.SEARCH_APPS,
                    title = getString(R.string.menu_button_search_title),
                    subtitle = getString(R.string.menu_button_search_subtitle),
                    iconRes = R.drawable.ic_search
                ),
                LauncherListItem.SettingRow(
                    action = SettingAction.LAUNCHER_SETTINGS,
                    title = getString(R.string.menu_button_settings_title),
                    subtitle = getString(R.string.menu_button_settings_subtitle),
                    iconRes = R.drawable.ic_settings
                ),
                LauncherListItem.SettingRow(
                    action = SettingAction.CHOOSE_FAVORITES,
                    title = getString(R.string.menu_button_choose_favorites_title),
                    subtitle = getString(R.string.menu_button_choose_favorites_subtitle),
                    iconRes = R.drawable.ic_star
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
        favoritesPickerController.hideKeyboard()
        fadeOutOverlay(focusedSectionOverlay)
        fadeOutOverlay(searchOverlay)
        fadeOutOverlay(chooseFavoritesOverlay)
        fadeOutOverlay(appearanceOverlay)
        setLetterSearchFabVisible(false)

        mainList.animate().cancel()
        mainList.animate()
            .alpha(1f)
            .setDuration(160L)
            .setInterpolator(easeOutCurve)
            .start()
        mainLayoutManager.scrollToPositionWithOffset(0, 0)

        waveAlphabetView.setHighlightedItem(WaveAlphabetView.RailItem.Favorites)
        if (!keepDim) {
            animateDim(visible = false)
        }
        updateSystemBars()
    }

    private fun showSectionMode(sectionKey: String) {
        currentMode = Mode.Section(sectionKey)
        hideKeyboard()
        favoritesPickerController.hideKeyboard()
        fadeOutOverlay(searchOverlay)
        fadeOutOverlay(chooseFavoritesOverlay)
        fadeOutOverlay(appearanceOverlay)
        updateFocusedOverlayPadding()
        bindFocusedSection(sectionKey)
        showOverlay(focusedSectionOverlay)
        setLetterSearchFabVisible(true)
        hideMainList()
        animateDim(visible = false)
        updateSystemBars()
    }

    private fun showSettingsMode() {
        currentMode = Mode.Settings
        hideKeyboard()
        favoritesPickerController.hideKeyboard()
        fadeOutOverlay(searchOverlay)
        fadeOutOverlay(chooseFavoritesOverlay)
        fadeOutOverlay(appearanceOverlay)
        updateFocusedOverlayPadding()
        bindSettingsSection()
        showOverlay(focusedSectionOverlay)
        setLetterSearchFabVisible(false)
        hideMainList()
        animateDim(visible = false)
        updateSystemBars()
    }

    private fun showSearchMode() {
        currentMode = Mode.Search
        favoritesPickerController.hideKeyboard()
        fadeOutOverlay(focusedSectionOverlay)
        fadeOutOverlay(chooseFavoritesOverlay)
        fadeOutOverlay(appearanceOverlay)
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

    private fun showChooseFavoritesMode() {
        currentMode = Mode.ChooseFavorites
        hideKeyboard()
        fadeOutOverlay(focusedSectionOverlay)
        fadeOutOverlay(searchOverlay)
        fadeOutOverlay(appearanceOverlay)
        setLetterSearchFabVisible(false)
        favoritesPickerController.open(
            installedApps = allApps,
            currentFavoriteKeys = favoritesStore.getFavoriteKeys(allApps)
        )
        showOverlay(chooseFavoritesOverlay)
        hideMainList()
        animateDim(visible = true)
    }

    private fun showAppearanceMode() {
        currentMode = Mode.Appearance
        hideKeyboard()
        favoritesPickerController.hideKeyboard()
        fadeOutOverlay(focusedSectionOverlay)
        fadeOutOverlay(searchOverlay)
        fadeOutOverlay(chooseFavoritesOverlay)
        setLetterSearchFabVisible(false)

        val favoriteKeys = favoritesStore.getFavoriteKeys(allApps)
        val appsByKey = allApps.associateBy { it.componentKey }
        val previewApps = favoriteKeys.mapNotNull { appsByKey[it] }.ifEmpty { allApps }

        appearanceController.open(appearance, previewApps, backgroundBitmap, getBatteryPercent())
        showOverlay(appearanceOverlay)
        hideMainList()
        animateDim(visible = false)
        updateSystemBars()
    }

    private fun loadBackgroundImageAsync() {
        if (!backgroundImageStore.hasImage()) return
        backgroundExecutor.execute {
            val loaded = backgroundImageStore.loadBitmap()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                backgroundBitmap = loaded
                val updated = appearance.copy(hasBackgroundImage = loaded != null)
                applyAppearance(updated)
                if (currentMode == Mode.Appearance) {
                    appearanceController.updateBackgroundBitmap(loaded, updated)
                }
            }
        }
    }

    private fun applyAppearance(config: AppearanceConfig) {
        appearance = config
        launcherRoot.setBackgroundColor(config.backgroundColor)

        val bmp = backgroundBitmap
        val showImage = bmp != null && config.hasBackgroundImage
        if (showImage) {
            homeBackgroundImage.setImageBitmap(bmp)
            homeBackgroundImage.visibility = View.VISIBLE
            homeImageScrim.visibility = View.VISIBLE
            contourBackgroundView.visibility = View.GONE
        } else {
            homeBackgroundImage.setImageDrawable(null)
            homeBackgroundImage.visibility = View.GONE
            homeImageScrim.visibility = View.GONE
            contourBackgroundView.visibility = View.VISIBLE
            contourBackgroundView.setLineColor(config.contourColor)
        }

        activeDimOverlay.setBackgroundColor(config.dimOverlayColor)
        updateSystemBars()

        waveAlphabetView.visibility = if (config.showAlphabet) View.VISIBLE else View.GONE
        waveAlphabetView.applyAppearance(config)

        val fabBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(config.accentColor)
        }
        letterSearchFab.background = fabBg
        letterSearchFab.setColorFilter(config.onAccentColor)

        focusedSectionTitle.setTextColor(config.accentColor)
        searchInput.setTextColor(config.primaryTextColor)
        searchInput.setHintTextColor(config.disabledTextColor)
        searchEmptyText.setTextColor(config.secondaryTextColor)

        mainAdapter.setAppearance(config)
        focusedAdapter.setAppearance(config)
        searchAdapter.setAppearance(config)
        favoritesPickerController.applyAppearance(config)
    }

    private fun updateSystemBars() {
        val lightBars = if (currentMode == Mode.Appearance || currentMode == Mode.ChooseFavorites) {
            appearance.isLight
        } else {
            appearance.homeLightSystemBars
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = lightBars
            isAppearanceLightNavigationBars = lightBars
        }
    }

    private fun setLetterSearchFabVisible(visible: Boolean) {
        letterSearchFab.animate().cancel()
        if (visible) {
            val wasVisible = letterSearchFab.visibility == View.VISIBLE
            letterSearchFab.visibility = View.VISIBLE
            if (!wasVisible) {
                letterSearchFab.alpha = 0f
                letterSearchFab.scaleX = 0.8f
                letterSearchFab.scaleY = 0.8f
            }
            letterSearchFab.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(180L)
                .setInterpolator(easeOutCurve)
                .withEndAction(null)
                .start()
        } else if (letterSearchFab.visibility == View.VISIBLE) {
            letterSearchFab.animate()
                .alpha(0f)
                .scaleX(0.8f)
                .scaleY(0.8f)
                .setDuration(140L)
                .setInterpolator(easeOutCurve)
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
            .setDuration(200L)
            .setInterpolator(easeOutCurve)
            .withEndAction(null)
            .start()
    }

    private fun fadeOutOverlay(overlay: View) {
        if (overlay.visibility == View.VISIBLE) {
            overlay.animate().cancel()
            overlay.animate()
                .alpha(0f)
                .setDuration(160L)
                .setInterpolator(easeOutCurve)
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
            .setDuration(140L)
            .setInterpolator(easeOutCurve)
            .start()
    }

    private fun animateDim(visible: Boolean) {
        val targetAlpha = if (visible) 1f else 0f
        activeDimOverlay.animate().cancel()
        activeDimOverlay.animate()
            .alpha(targetAlpha)
            .setDuration(200L)
            .setInterpolator(easeOutCurve)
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

        val sheetRoot = sheetView.findViewById<View>(R.id.sheetRoot)
        sheetRoot.setPadding(
            sheetRoot.paddingLeft,
            sheetRoot.paddingTop,
            sheetRoot.paddingRight,
            sheetRoot.paddingBottom + insetBottom
        )

        val isFav = favoritesStore.isFavorite(app.componentKey, allApps)
        val iconView = sheetView.findViewById<ImageView>(R.id.sheetAppIcon)
        IconStyler.apply(iconView, app.icon, appearance)
        styleBottomSheetHeader(sheetView)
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

        addSheetAction(
            parent = actionsContainer,
            iconRes = R.drawable.ic_star,
            labelRes = R.string.menu_choose_favorites
        ) {
            dialog.dismiss()
            showChooseFavoritesMode()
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
        showThemedBottomSheet(dialog)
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

        val left = row.paddingLeft
        val top = row.paddingTop
        val right = row.paddingRight
        val bottom = row.paddingBottom
        row.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpToPx(16).toFloat()
            setColor(appearance.elevatedColor)
            setStroke(dpToPx(1), appearance.borderColor)
        }
        row.setPadding(left, top, right, bottom)

        icon.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(appearance.surfaceColor)
        }
        icon.setImageResource(iconRes)
        if (!isDanger) {
            icon.setColorFilter(appearance.primaryTextColor)
            label.setTextColor(appearance.primaryTextColor)
        } else {
            label.setTextColor(ContextCompat.getColor(this, R.color.launcher_danger))
        }
        label.setText(labelRes)
        row.setOnClickListener { onClick() }
        parent.addView(row)
    }

    private fun styleBottomSheetHeader(sheetView: View) {
        val container = sheetView.findViewById<View>(R.id.sheetContainer)
        val left = container.paddingLeft
        val top = container.paddingTop
        val right = container.paddingRight
        val bottom = container.paddingBottom
        container.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpToPx(24).toFloat()
            setColor(appearance.surfaceColor)
            setStroke(dpToPx(1), appearance.borderColor)
        }
        container.setPadding(left, top, right, bottom)
        sheetView.findViewById<TextView>(R.id.sheetAppName)
            .setTextColor(appearance.primaryTextColor)
        sheetView.findViewById<TextView>(R.id.sheetAppSubtitle)
            .setTextColor(appearance.secondaryTextColor)
    }

    private fun handleSettingClick(action: SettingAction) {
        when (action) {
            SettingAction.SEARCH_APPS -> showSearchMode()
            SettingAction.LAUNCHER_SETTINGS -> showLauncherSettingsBottomSheet()
            SettingAction.CHOOSE_FAVORITES -> showChooseFavoritesMode()
        }
    }

    private fun showLauncherSettingsBottomSheet() {
        val dialog = BottomSheetDialog(this, R.style.Theme_OpenLauncher_BottomSheet)
        val sheetView = LayoutInflater.from(this)
            .inflate(R.layout.bottom_sheet_app_actions, null, false)

        val sheetRoot = sheetView.findViewById<View>(R.id.sheetRoot)
        sheetRoot.setPadding(
            sheetRoot.paddingLeft,
            sheetRoot.paddingTop,
            sheetRoot.paddingRight,
            sheetRoot.paddingBottom + insetBottom
        )

        val isDefault = roleHelper.isDefaultHomeLauncher()
        val versionName = getAppVersionName()
        styleBottomSheetHeader(sheetView)
        sheetView.findViewById<ImageView>(R.id.sheetAppIcon).setImageResource(R.mipmap.ic_launcher)
        sheetView.findViewById<TextView>(R.id.sheetAppName).setText(R.string.app_name)
        sheetView.findViewById<TextView>(R.id.sheetAppSubtitle).text = getString(
            if (isDefault) R.string.launcher_sheet_subtitle_active else R.string.launcher_sheet_subtitle_preview,
            versionName
        )

        val actionsContainer = sheetView.findViewById<LinearLayout>(R.id.sheetActionsContainer)

        addSheetAction(
            parent = actionsContainer,
            iconRes = R.drawable.ic_appearance,
            labelRes = R.string.setting_appearance_title
        ) {
            dialog.dismiss()
            showAppearanceMode()
        }

        addSheetAction(
            parent = actionsContainer,
            iconRes = R.drawable.ic_home,
            labelRes = R.string.setting_choose_launcher_title
        ) {
            dialog.dismiss()
            requestDefaultLauncher()
        }

        addSheetAction(
            parent = actionsContainer,
            iconRes = R.drawable.ic_settings,
            labelRes = R.string.setting_system_settings_title
        ) {
            dialog.dismiss()
            openSystemSettings()
        }

        addSheetAction(
            parent = actionsContainer,
            iconRes = R.drawable.ic_info,
            labelRes = R.string.setting_launcher_info_title
        ) {
            dialog.dismiss()
            openOwnAppInfo()
        }

        dialog.setContentView(sheetView)
        showThemedBottomSheet(dialog)
    }

    private fun showThemedBottomSheet(dialog: BottomSheetDialog) {
        dialog.setOnShowListener {
            dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
                ?.setBackgroundColor(Color.TRANSPARENT)
            dialog.window?.let { win ->
                WindowCompat.getInsetsController(win, win.decorView).apply {
                    isAppearanceLightStatusBars = appearance.isLight
                    isAppearanceLightNavigationBars = appearance.isLight
                }
            }
        }
        dialog.show()
    }

    private fun openOwnAppInfo() {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                this,
                R.string.launcher_settings_unavailable,
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun getAppVersionName(): String {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0)
            }
            info.versionName ?: "1.0"
        } catch (_: Exception) {
            "1.0"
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

    private fun getBatteryPercent(): Int {
        val manager = getSystemService(BatteryManager::class.java)
        val level = manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        return if (level in 0..100) level else 100
    }

    private fun dpToPx(dp: Int): Int = (dp * resources.displayMetrics.density).toInt()
}
