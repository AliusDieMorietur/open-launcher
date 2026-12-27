package com.example.openlauncher

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextClock
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class SettingAction {
    SEARCH_APPS,
    LAUNCHER_SETTINGS,
    CHOOSE_FAVORITES
}

sealed class LauncherListItem {
    data class ClockHeader(
        val batteryPercent: Int,
        val hasUnderClockWidget: Boolean = false,
        val weather: WeatherSnapshot? = null
    ) : LauncherListItem()

    data class UnderClockWidget(
        val selection: BottomWidgetSelection
    ) : LauncherListItem()

    data class SectionHeader(
        val title: String,
        val railItem: WaveAlphabetView.RailItem,
        val extraTopSpace: Boolean = false
    ) : LauncherListItem()

    data class AppRow(
        val app: AppEntry,
        val inFavoritesSection: Boolean,
        val railItem: WaveAlphabetView.RailItem
    ) : LauncherListItem()

    data class HintRow(val text: String) : LauncherListItem()

    data class SettingRow(
        val action: SettingAction,
        val title: String,
        val subtitle: String,
        @param:DrawableRes val iconRes: Int
    ) : LauncherListItem()
}

class LauncherListAdapter(
    private val onAppClick: (AppEntry, View) -> Unit,
    private val onAppLongClick: (AppEntry, Boolean, View) -> Unit,
    private val onSettingClick: (SettingAction) -> Unit,
    private val onClockClick: () -> Unit = {},
    private val onWeatherClick: () -> Unit = {},
    private val onBindUnderClockWidget: (FrameLayout, BottomWidgetSelection) -> Unit = { _, _ -> }
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private var items: List<LauncherListItem> = emptyList()
    private var appearance: AppearanceConfig = AppearanceConfig()

    fun setAppearance(config: AppearanceConfig) {
        appearance = config
        notifyDataSetChanged()
    }

    fun submitItems(newItems: List<LauncherListItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    fun getItemAt(position: Int): LauncherListItem? = items.getOrNull(position)

    override fun getItemCount(): Int = items.size

    override fun getItemViewType(position: Int): Int = when (items[position]) {
        is LauncherListItem.ClockHeader -> TYPE_CLOCK
        is LauncherListItem.UnderClockWidget -> TYPE_CLOCK_WIDGET
        is LauncherListItem.SectionHeader -> TYPE_SECTION
        is LauncherListItem.AppRow -> TYPE_APP
        is LauncherListItem.HintRow -> TYPE_HINT
        is LauncherListItem.SettingRow -> TYPE_SETTING
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_CLOCK -> ClockViewHolder(
                inflater.inflate(R.layout.item_clock_header, parent, false)
            )

            TYPE_CLOCK_WIDGET -> ClockWidgetViewHolder(
                inflater.inflate(R.layout.item_clock_widget, parent, false)
            )

            TYPE_SECTION -> SectionViewHolder(
                inflater.inflate(R.layout.item_section_header, parent, false)
            )

            TYPE_APP -> AppViewHolder(
                inflater.inflate(R.layout.item_launcher_app, parent, false)
            )

            TYPE_HINT -> HintViewHolder(
                inflater.inflate(R.layout.item_hint_row, parent, false)
            )

            TYPE_SETTING -> SettingViewHolder(
                inflater.inflate(R.layout.item_setting_row, parent, false)
            )

            else -> throw IllegalArgumentException("Unknown viewType: $viewType")
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = items[position]) {
            is LauncherListItem.ClockHeader -> (holder as ClockViewHolder).bind(item, appearance)
            is LauncherListItem.UnderClockWidget -> (holder as ClockWidgetViewHolder).bind(item)
            is LauncherListItem.SectionHeader -> (holder as SectionViewHolder).bind(item, appearance)
            is LauncherListItem.AppRow -> (holder as AppViewHolder).bind(item, appearance)
            is LauncherListItem.HintRow -> (holder as HintViewHolder).bind(item, appearance)
            is LauncherListItem.SettingRow -> (holder as SettingViewHolder).bind(item, appearance)
        }
    }

    private inner class ClockViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val headerRoot: View = view.findViewById(R.id.clockHeaderRoot)
        private val clockText: TextClock = view.findViewById(R.id.clockText)
        private val accentDot: View = view.findViewById(R.id.clockAccentDot)
        private val dateText: TextView = view.findViewById(R.id.dateText)
        private val weatherRow: View = view.findViewById(R.id.weatherRow)
        private val weatherIcon: ImageView = view.findViewById(R.id.weatherIcon)
        private val weatherText: TextView = view.findViewById(R.id.weatherText)
        private val density = view.resources.displayMetrics.density

        fun bind(item: LauncherListItem.ClockHeader, config: AppearanceConfig) {
            val now = Date()
            val locale = Locale.getDefault()
            val dateStr = SimpleDateFormat("EEE, d MMM", locale).format(now)

            val bottomPad = ((if (item.hasUnderClockWidget) 16f else 36f) * density).toInt()
            headerRoot.setPadding(
                headerRoot.paddingLeft,
                headerRoot.paddingTop,
                headerRoot.paddingRight,
                bottomPad
            )

            clockText.setTextColor(config.homeTextPrimary)
            accentDot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(config.accentColor)
            }
            dateText.setTextColor(config.homeTextSecondary)
            dateText.text = "$dateStr  ·  ${item.batteryPercent}%"

            val weather = item.weather
            weatherIcon.setImageResource(weather?.iconRes() ?: R.drawable.ic_weather_cloud)
            weatherIcon.setColorFilter(config.accentColor)
            weatherText.setTextColor(config.homeTextSecondary)
            weatherText.text = weather?.formattedSummary()
                ?: itemView.context.getString(R.string.weather_fallback_label)

            val shadow = if (config.hasBackgroundImage) 0xB3000000.toInt() else Color.TRANSPARENT
            val radius = if (config.hasBackgroundImage) 6f else 0f
            clockText.setShadowLayer(radius, 0f, 2f, shadow)
            dateText.setShadowLayer(radius, 0f, 1.5f, shadow)
            weatherText.setShadowLayer(radius, 0f, 1.5f, shadow)

            clockText.setOnClickListener { onClockClick() }
            weatherRow.setOnClickListener { onWeatherClick() }
        }
    }

    private inner class ClockWidgetViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val slotContainer: FrameLayout = view.findViewById(R.id.clockWidgetSlot)

        fun bind(item: LauncherListItem.UnderClockWidget) {
            onBindUnderClockWidget(slotContainer, item.selection)
        }
    }

    private class SectionViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val titleText: TextView = view.findViewById(R.id.sectionHeaderText)
        private val density = view.resources.displayMetrics.density

        fun bind(item: LauncherListItem.SectionHeader, config: AppearanceConfig) {
            titleText.text = item.title
            titleText.setTextColor(config.accentColor)
            val topPad = ((if (item.extraTopSpace) 40f else 24f) * density).toInt()
            titleText.setPadding(
                titleText.paddingLeft,
                topPad,
                titleText.paddingRight,
                titleText.paddingBottom
            )
        }
    }

    private inner class AppViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val iconView: ImageView = view.findViewById(R.id.appIcon)
        private val labelView: TextView = view.findViewById(R.id.appLabel)

        fun bind(item: LauncherListItem.AppRow, config: AppearanceConfig) {
            IconStyler.apply(iconView, item.app.icon, config)
            labelView.text = item.app.label
            labelView.textSize = config.textSizeSp
            labelView.setTextColor(config.homeTextPrimary)
            val shadow = if (config.hasBackgroundImage) 0xB3000000.toInt() else Color.TRANSPARENT
            val radius = if (config.hasBackgroundImage) 5f else 0f
            labelView.setShadowLayer(radius, 0f, 1.5f, shadow)
            itemView.setOnClickListener { onAppClick(item.app, iconView) }
            itemView.setOnLongClickListener {
                onAppLongClick(item.app, item.inFavoritesSection, itemView)
                true
            }
        }
    }

    private class HintViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val hintText: TextView = view.findViewById(R.id.hintText)

        fun bind(item: LauncherListItem.HintRow, config: AppearanceConfig) {
            hintText.text = item.text
            hintText.setTextColor(config.disabledTextColor)
        }
    }

    private inner class SettingViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val iconView: ImageView = view.findViewById(R.id.settingIcon)
        private val titleView: TextView = view.findViewById(R.id.settingTitle)
        private val subtitleView: TextView = view.findViewById(R.id.settingSubtitle)
        private val density = view.resources.displayMetrics.density

        fun bind(item: LauncherListItem.SettingRow, config: AppearanceConfig) {
            val left = itemView.paddingLeft
            val top = itemView.paddingTop
            val right = itemView.paddingRight
            val bottom = itemView.paddingBottom
            itemView.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 16f * density
                setColor(config.surfaceColor)
                setStroke((1f * density).toInt(), config.borderColor)
            }
            itemView.setPadding(left, top, right, bottom)

            iconView.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(config.elevatedColor)
            }
            iconView.setImageResource(item.iconRes)
            iconView.setColorFilter(config.primaryTextColor)

            titleView.text = item.title
            titleView.setTextColor(config.primaryTextColor)
            subtitleView.text = item.subtitle
            subtitleView.setTextColor(config.secondaryTextColor)
            itemView.setOnClickListener { onSettingClick(item.action) }
        }
    }

    companion object {
        private const val TYPE_CLOCK = 0
        private const val TYPE_SECTION = 1
        private const val TYPE_APP = 2
        private const val TYPE_HINT = 3
        private const val TYPE_SETTING = 4
        private const val TYPE_CLOCK_WIDGET = 5
    }
}
