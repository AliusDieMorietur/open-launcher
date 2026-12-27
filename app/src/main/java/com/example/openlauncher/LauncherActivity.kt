package com.example.openlauncher

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.os.UserHandle
import android.provider.Settings
import android.view.Menu
import android.view.View
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class LauncherActivity : AppCompatActivity() {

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

    private lateinit var waveAlphabetView: WaveAlphabetView

    private val backgroundExecutor = Executors.newSingleThreadExecutor()
    private var launcherAppsService: LauncherApps? = null

    private var allApps: List<AppEntry> = emptyList()
    private var appsBySection: Map<String, List<AppEntry>> = emptyMap()
    private var sectionPositions: Map<WaveAlphabetView.RailItem, Int> = emptyMap()
    private var activeFocusedSection: String? = null
    private var roleRequestLaunchedAtMs: Long = 0L

    private val requestRoleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val elapsedMs = SystemClock.elapsedRealtime() - roleRequestLaunchedAtMs
        rebuildVisibleList()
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
        waveAlphabetView = findViewById(R.id.waveAlphabetView)

        setupLists()
        setupWaveRail()
        applySystemBarInsets()
        setupBackHandling()

        focusedSectionOverlay.setOnClickListener {
            dismissFocusedSection(returnToHome = false)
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
            rebuildVisibleList()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Pressing Home while already on the launcher snaps cleanly back to Favorites on top.
        dismissFocusedSection(returnToHome = true)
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
        mainList.setHasFixedSize(false)

        mainList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (activeFocusedSection != null) return
                val firstVisible = mainLayoutManager.findFirstVisibleItemPosition()
                if (firstVisible == RecyclerView.NO_POSITION) return
                val item = mainAdapter.getItemAt(firstVisible) ?: return
                val railItem = when (item) {
                    is LauncherListItem.ClockHeader,
                    is LauncherListItem.HintRow -> WaveAlphabetView.RailItem.Favorites

                    is LauncherListItem.SectionHeader -> item.railItem
                    is LauncherListItem.AppRow -> item.railItem
                    is LauncherListItem.SettingRow -> WaveAlphabetView.RailItem.Settings
                }
                waveAlphabetView.setHighlightedItem(railItem)
            }
        })

        focusedAdapter = LauncherListAdapter(
            onAppClick = ::handleAppClick,
            onAppLongClick = ::handleAppLongClick,
            onSettingClick = ::handleSettingClick
        )
        focusedSectionList.layoutManager = LinearLayoutManager(this)
        focusedSectionList.adapter = focusedAdapter
    }

    private fun setupWaveRail() {
        waveAlphabetView.listener = object : WaveAlphabetView.Listener {
            override fun onScrubStart() {
                animateDim(visible = true)
            }

            override fun onItemSelected(item: WaveAlphabetView.RailItem) {
                when (item) {
                    WaveAlphabetView.RailItem.Favorites -> {
                        hideFocusedSectionImmediate()
                        scrollMainListTo(WaveAlphabetView.RailItem.Favorites)
                    }

                    WaveAlphabetView.RailItem.Settings -> {
                        hideFocusedSectionImmediate()
                        scrollMainListTo(WaveAlphabetView.RailItem.Settings)
                    }

                    is WaveAlphabetView.RailItem.Section -> {
                        showFocusedSection(item.key)
                    }
                }
            }

            override fun onScrubEnd(finalItem: WaveAlphabetView.RailItem?) {
                if (finalItem !is WaveAlphabetView.RailItem.Section) {
                    animateDim(visible = false)
                }
            }
        }
    }

    private fun applySystemBarInsets() {
        val root = findViewById<View>(R.id.launcherRoot)
        val baseMainBottom = mainList.paddingBottom
        val baseFocusedEnd = focusedSectionOverlay.paddingEnd

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            mainList.setPadding(
                insets.left,
                insets.top,
                insets.right,
                baseMainBottom + insets.bottom
            )
            focusedSectionOverlay.setPadding(
                insets.left,
                insets.top + dpToPx(24),
                baseFocusedEnd + insets.right,
                insets.bottom + dpToPx(24)
            )
            waveAlphabetView.setPadding(
                0,
                insets.top,
                insets.right,
                insets.bottom
            )
            WindowInsetsCompat.CONSUMED
        }
    }

    private fun setupBackHandling() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (activeFocusedSection != null) {
                        dismissFocusedSection(returnToHome = true)
                        return
                    }
                    val firstVisible = mainLayoutManager.findFirstVisibleItemPosition()
                    if (firstVisible > 0) {
                        mainList.smoothScrollToPosition(0)
                        waveAlphabetView.setHighlightedItem(WaveAlphabetView.RailItem.Favorites)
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
                rebuildVisibleList()
            }
        }
    }

    private fun rebuildVisibleList() {
        val grouped = LinkedHashMap<String, MutableList<AppEntry>>()
        for (app in allApps) {
            grouped.getOrPut(app.sectionKey) { mutableListOf() }.add(app)
        }
        appsBySection = grouped

        val favoriteKeys = favoritesStore.getFavoriteKeys(allApps)
        val appsByKey = allApps.associateBy { it.componentKey }
        val favoriteApps = favoriteKeys.mapNotNull { appsByKey[it] }

        val items = mutableListOf<LauncherListItem>()
        val positions = HashMap<WaveAlphabetView.RailItem, Int>()

        // Top of list: Clock + Date + Favorites (☆)
        positions[WaveAlphabetView.RailItem.Favorites] = 0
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

        // Middle of list: All apps grouped by section (#, A..Z)
        var isFirstAppSection = true
        for ((sectionKey, sectionApps) in grouped) {
            val railItem = WaveAlphabetView.RailItem.Section(sectionKey)
            positions[railItem] = items.size
            items.add(
                LauncherListItem.SectionHeader(
                    title = sectionKey,
                    railItem = railItem,
                    extraTopSpace = isFirstAppSection
                )
            )
            isFirstAppSection = false
            for (app in sectionApps) {
                items.add(
                    LauncherListItem.AppRow(
                        app = app,
                        inFavoritesSection = false,
                        railItem = railItem
                    )
                )
            }
        }

        // Bottom of list: Settings (○)
        val settingsRailItem = WaveAlphabetView.RailItem.Settings
        positions[settingsRailItem] = items.size
        items.add(
            LauncherListItem.SectionHeader(
                title = getString(R.string.section_settings),
                railItem = settingsRailItem,
                extraTopSpace = true
            )
        )

        val isDefault = roleHelper.isDefaultHomeLauncher()
        items.add(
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
            )
        )
        items.add(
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
            )
        )
        items.add(
            LauncherListItem.SettingRow(
                action = SettingAction.SYSTEM_SETTINGS,
                title = getString(R.string.setting_system_settings_title),
                subtitle = getString(R.string.setting_system_settings_subtitle),
                iconRes = R.drawable.ic_settings
            )
        )

        sectionPositions = positions
        mainAdapter.submitItems(items)
        waveAlphabetView.setSections(grouped.keys.toList())

        // Keep focused section refreshed if open (e.g. after toggling favorite).
        activeFocusedSection?.let { openSection ->
            if (grouped.containsKey(openSection)) {
                bindFocusedSection(openSection)
            } else {
                dismissFocusedSection(returnToHome = false)
            }
        }
    }

    private fun showFocusedSection(sectionKey: String) {
        activeFocusedSection = sectionKey
        bindFocusedSection(sectionKey)

        if (focusedSectionOverlay.visibility != View.VISIBLE) {
            focusedSectionOverlay.visibility = View.VISIBLE
            focusedSectionOverlay.animate().cancel()
            focusedSectionOverlay.alpha = 0f
            focusedSectionOverlay.animate()
                .alpha(1f)
                .setDuration(130L)
                .start()
        }
        mainList.animate().cancel()
        mainList.animate()
            .alpha(0f)
            .setDuration(110L)
            .start()
        animateDim(visible = true)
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

    private fun hideFocusedSectionImmediate() {
        activeFocusedSection = null
        if (focusedSectionOverlay.visibility == View.VISIBLE) {
            focusedSectionOverlay.animate().cancel()
            focusedSectionOverlay.alpha = 0f
            focusedSectionOverlay.visibility = View.GONE
        }
        mainList.animate().cancel()
        mainList.alpha = 1f
    }

    private fun dismissFocusedSection(returnToHome: Boolean) {
        activeFocusedSection = null
        if (focusedSectionOverlay.visibility == View.VISIBLE) {
            focusedSectionOverlay.animate().cancel()
            focusedSectionOverlay.animate()
                .alpha(0f)
                .setDuration(140L)
                .withEndAction {
                    focusedSectionOverlay.visibility = View.GONE
                }
                .start()
        }
        mainList.animate().cancel()
        mainList.animate()
            .alpha(1f)
            .setDuration(140L)
            .start()
        animateDim(visible = false)

        if (returnToHome) {
            scrollMainListTo(WaveAlphabetView.RailItem.Favorites)
            waveAlphabetView.setHighlightedItem(WaveAlphabetView.RailItem.Favorites)
        }
    }

    private fun scrollMainListTo(railItem: WaveAlphabetView.RailItem) {
        val pos = sectionPositions[railItem] ?: return
        mainLayoutManager.scrollToPositionWithOffset(pos, 0)
        waveAlphabetView.setHighlightedItem(railItem)
    }

    private fun animateDim(visible: Boolean) {
        val targetAlpha = if (visible) 1f else 0f
        activeDimOverlay.animate().cancel()
        activeDimOverlay.animate()
            .alpha(targetAlpha)
            .setDuration(180L)
            .start()
    }

    private fun handleAppClick(app: AppEntry, iconView: View) {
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
        if (activeFocusedSection != null) {
            dismissFocusedSection(returnToHome = true)
        }
    }

    private fun handleAppLongClick(app: AppEntry, inFavoritesSection: Boolean, anchor: View) {
        val popup = PopupMenu(this, anchor)
        val menu = popup.menu
        val isFav = favoritesStore.isFavorite(app.componentKey, allApps)

        menu.add(
            Menu.NONE,
            MENU_TOGGLE_FAVORITE,
            0,
            if (isFav) R.string.menu_remove_favorite else R.string.menu_add_favorite
        )
        if (inFavoritesSection && isFav) {
            val favKeys = favoritesStore.getFavoriteKeys(allApps)
            val idx = favKeys.indexOf(app.componentKey)
            if (idx > 0) {
                menu.add(Menu.NONE, MENU_MOVE_UP, 1, R.string.menu_move_up)
            }
            if (idx in 0 until favKeys.lastIndex) {
                menu.add(Menu.NONE, MENU_MOVE_DOWN, 2, R.string.menu_move_down)
            }
        }
        menu.add(Menu.NONE, MENU_APP_INFO, 3, R.string.menu_app_info)

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MENU_TOGGLE_FAVORITE -> {
                    val added = favoritesStore.toggleFavorite(app.componentKey, allApps)
                    rebuildVisibleList()
                    Toast.makeText(
                        this,
                        getString(
                            if (added) R.string.toast_added_favorite else R.string.toast_removed_favorite,
                            app.label
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                    true
                }

                MENU_MOVE_UP -> {
                    if (favoritesStore.moveFavorite(app.componentKey, -1, allApps)) {
                        rebuildVisibleList()
                    }
                    true
                }

                MENU_MOVE_DOWN -> {
                    if (favoritesStore.moveFavorite(app.componentKey, 1, allApps)) {
                        rebuildVisibleList()
                    }
                    true
                }

                MENU_APP_INFO -> {
                    appRepository.openAppInfo(app)
                    true
                }

                else -> false
            }
        }
        popup.show()
    }

    private fun handleSettingClick(action: SettingAction) {
        when (action) {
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

    companion object {
        private const val MENU_TOGGLE_FAVORITE = 1
        private const val MENU_MOVE_UP = 2
        private const val MENU_MOVE_DOWN = 3
        private const val MENU_APP_INFO = 4
    }
}
