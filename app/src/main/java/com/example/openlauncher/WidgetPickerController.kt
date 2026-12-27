package com.example.openlauncher

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.Editable
import android.text.TextWatcher
import android.util.DisplayMetrics
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.Locale
import kotlin.math.ceil

class WidgetPickerController(
    private val overlayRoot: View,
    private val onSelectBuiltIn: (BottomWidgetType) -> Unit,
    private val onSelectAppWidget: (InstalledWidgetEntry) -> Unit,
    private val onClose: () -> Unit
) {

    private val backButton: ImageButton = overlayRoot.findViewById(R.id.widgetPickerBackButton)
    private val titleText: TextView = overlayRoot.findViewById(R.id.widgetPickerTitle)
    private val searchBox: View = overlayRoot.findViewById(R.id.widgetPickerSearchBox)
    private val searchIcon: ImageView = overlayRoot.findViewById(R.id.widgetPickerSearchIcon)
    private val searchInput: EditText = overlayRoot.findViewById(R.id.widgetPickerSearchInput)
    private val searchClear: ImageButton = overlayRoot.findViewById(R.id.widgetPickerSearchClear)
    private val emptyText: TextView = overlayRoot.findViewById(R.id.widgetPickerEmptyText)
    private val recyclerView: RecyclerView = overlayRoot.findViewById(R.id.widgetPickerList)

    private val density = overlayRoot.resources.displayMetrics.density
    private val baseListBottomPadding = recyclerView.paddingBottom

    private var appearance: AppearanceConfig = AppearanceConfig()
    private var currentSelection: BottomWidgetSelection = BottomWidgetSelection()
    private var installedWidgets: List<InstalledWidgetEntry> = emptyList()

    private val adapter = WidgetPickerAdapter(
        onSelectBuiltIn = { type ->
            hideKeyboard()
            onSelectBuiltIn(type)
        },
        onSelectAppWidget = { entry ->
            hideKeyboard()
            onSelectAppWidget(entry)
        }
    )

    init {
        recyclerView.layoutManager = LinearLayoutManager(overlayRoot.context)
        recyclerView.adapter = adapter

        backButton.setOnClickListener {
            hideKeyboard()
            onClose()
        }

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val query = s?.toString().orEmpty()
                searchClear.visibility = if (query.isNotEmpty()) View.VISIBLE else View.GONE
                rebuildRows(query)
            }
        })

        searchClear.setOnClickListener {
            searchInput.text?.clear()
        }

        recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    hideKeyboard()
                }
            }
        })
    }

    fun applyAppearance(config: AppearanceConfig) {
        appearance = config
        overlayRoot.setBackgroundColor(config.backgroundColor)
        titleText.setTextColor(config.primaryTextColor)
        backButton.setColorFilter(config.primaryTextColor)
        searchIcon.setColorFilter(config.secondaryTextColor)
        searchInput.setTextColor(config.primaryTextColor)
        searchInput.setHintTextColor(config.disabledTextColor)
        emptyText.setTextColor(config.secondaryTextColor)

        val left = searchBox.paddingLeft
        val top = searchBox.paddingTop
        val right = searchBox.paddingRight
        val bottom = searchBox.paddingBottom
        searchBox.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 24f * density
            setColor(config.surfaceColor)
            setStroke((1f * density).toInt(), config.borderColor)
        }
        searchBox.setPadding(left, top, right, bottom)

        adapter.setAppearance(config)
    }

    fun open(titleRes: Int, selection: BottomWidgetSelection, widgets: List<InstalledWidgetEntry>) {
        titleText.setText(titleRes)
        currentSelection = selection
        installedWidgets = widgets
        searchInput.text?.clear()
        rebuildRows("")
        recyclerView.scrollToPosition(0)
    }

    fun updateLoadedWidgets(widgets: List<InstalledWidgetEntry>) {
        installedWidgets = widgets
        rebuildRows(searchInput.text?.toString().orEmpty())
    }

    fun updateInsets(left: Int, top: Int, right: Int, bottom: Int, imeBottom: Int) {
        overlayRoot.setPadding(left, top, right, 0)
        recyclerView.setPadding(
            0,
            0,
            0,
            baseListBottomPadding + maxOf(bottom, imeBottom)
        )
    }

    fun hideKeyboard() {
        val imm = overlayRoot.context.getSystemService(InputMethodManager::class.java)
        imm?.hideSoftInputFromWindow(searchInput.windowToken, 0)
        searchInput.clearFocus()
    }

    private fun rebuildRows(rawQuery: String) {
        val context = overlayRoot.context
        val query = rawQuery.trim().lowercase(Locale.getDefault())
        val rows = mutableListOf<WidgetPickerRow>()

        val builtInItems = listOf(
            WidgetPickerRow.BuiltInOption(
                type = BottomWidgetType.NONE,
                title = context.getString(R.string.widget_none_title),
                subtitle = context.getString(R.string.widget_none_subtitle),
                iconRes = R.drawable.ic_close,
                isSelected = currentSelection.type == BottomWidgetType.NONE
            ),
            WidgetPickerRow.BuiltInOption(
                type = BottomWidgetType.SEARCH_BAR,
                title = context.getString(R.string.widget_search_bar_title),
                subtitle = context.getString(R.string.widget_search_bar_subtitle),
                iconRes = R.drawable.ic_search,
                isSelected = currentSelection.type == BottomWidgetType.SEARCH_BAR
            )
        ).filter { option ->
            query.isEmpty() ||
                option.title.lowercase(Locale.getDefault()).contains(query) ||
                option.subtitle.lowercase(Locale.getDefault()).contains(query)
        }

        if (builtInItems.isNotEmpty()) {
            rows.add(WidgetPickerRow.Header(context.getString(R.string.widget_section_builtin)))
            rows.addAll(builtInItems)
        }

        val matchingWidgets = installedWidgets.filter { entry ->
            query.isEmpty() ||
                entry.widgetLabel.lowercase(Locale.getDefault()).contains(query) ||
                entry.appName.lowercase(Locale.getDefault()).contains(query)
        }

        if (matchingWidgets.isNotEmpty()) {
            rows.add(WidgetPickerRow.Header(context.getString(R.string.widget_section_apps)))
            for (entry in matchingWidgets) {
                val isSelected = currentSelection.type == BottomWidgetType.APP_WIDGET &&
                    currentSelection.providerKey == entry.providerKey
                rows.add(WidgetPickerRow.AppWidgetOption(entry = entry, isSelected = isSelected))
            }
        }

        emptyText.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        adapter.submitItems(rows)
    }

    companion object {
        fun loadInstalledWidgets(context: Context): List<InstalledWidgetEntry> {
            val manager = AppWidgetManager.getInstance(context)
            val pm = context.packageManager
            val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
            val selfPackage = context.packageName

            return manager.installedProviders
                .asSequence()
                .filter { it.provider != null && it.provider.packageName != selfPackage }
                .map { info ->
                    val pkg = info.provider.packageName
                    val appName = try {
                        val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L))
                        } else {
                            @Suppress("DEPRECATION")
                            pm.getApplicationInfo(pkg, 0)
                        }
                        pm.getApplicationLabel(appInfo)?.toString()?.trim().orEmpty().ifEmpty { pkg }
                    } catch (_: Exception) {
                        pkg
                    }
                    val widgetLabel = info.loadLabel(pm)?.trim().orEmpty().ifEmpty { appName }
                    val icon = try {
                        info.loadIcon(context, DisplayMetrics.DENSITY_DEFAULT)
                            ?: pm.getApplicationIcon(pkg)
                    } catch (_: Exception) {
                        null
                    }
                    val cols = ceil((info.minWidth / density) / 72f).toInt().coerceIn(1, 5)
                    val rows = ceil((info.minHeight / density) / 72f).toInt().coerceIn(1, 4)
                    InstalledWidgetEntry(
                        providerInfo = info,
                        providerKey = info.provider.flattenToString(),
                        widgetLabel = widgetLabel,
                        appName = appName,
                        sizeLabel = "$cols × $rows",
                        icon = icon
                    )
                }
                .sortedWith(
                    compareBy(
                        { it.appName.lowercase(Locale.getDefault()) },
                        { it.widgetLabel.lowercase(Locale.getDefault()) }
                    )
                )
                .toList()
        }
    }
}
