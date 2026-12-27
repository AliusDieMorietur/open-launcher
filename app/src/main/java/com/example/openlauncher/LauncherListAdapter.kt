package com.example.openlauncher

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.recyclerview.widget.RecyclerView

enum class SettingAction {
    SEARCH_APPS,
    SET_DEFAULT,
    EXIT_TO_DEFAULT,
    SYSTEM_SETTINGS
}

sealed class LauncherListItem {
    data class ClockHeader(val dateText: String) : LauncherListItem()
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
    private val onSettingClick: (SettingAction) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private var items: List<LauncherListItem> = emptyList()

    fun submitItems(newItems: List<LauncherListItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    fun getItemAt(position: Int): LauncherListItem? = items.getOrNull(position)

    override fun getItemCount(): Int = items.size

    override fun getItemViewType(position: Int): Int = when (items[position]) {
        is LauncherListItem.ClockHeader -> TYPE_CLOCK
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
            is LauncherListItem.ClockHeader -> (holder as ClockViewHolder).bind(item)
            is LauncherListItem.SectionHeader -> (holder as SectionViewHolder).bind(item)
            is LauncherListItem.AppRow -> (holder as AppViewHolder).bind(item)
            is LauncherListItem.HintRow -> (holder as HintViewHolder).bind(item)
            is LauncherListItem.SettingRow -> (holder as SettingViewHolder).bind(item)
        }
    }

    private class ClockViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val dateText: TextView = view.findViewById(R.id.dateText)

        fun bind(item: LauncherListItem.ClockHeader) {
            dateText.text = item.dateText
        }
    }

    private class SectionViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val titleText: TextView = view.findViewById(R.id.sectionHeaderText)
        private val density = view.resources.displayMetrics.density

        fun bind(item: LauncherListItem.SectionHeader) {
            titleText.text = item.title
            val topPad = ((if (item.extraTopSpace) 44f else 22f) * density).toInt()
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

        fun bind(item: LauncherListItem.AppRow) {
            iconView.setImageDrawable(item.app.icon)
            labelView.text = item.app.label
            itemView.setOnClickListener { onAppClick(item.app, iconView) }
            itemView.setOnLongClickListener {
                onAppLongClick(item.app, item.inFavoritesSection, itemView)
                true
            }
        }
    }

    private class HintViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val hintText: TextView = view.findViewById(R.id.hintText)

        fun bind(item: LauncherListItem.HintRow) {
            hintText.text = item.text
        }
    }

    private inner class SettingViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val iconView: ImageView = view.findViewById(R.id.settingIcon)
        private val titleView: TextView = view.findViewById(R.id.settingTitle)
        private val subtitleView: TextView = view.findViewById(R.id.settingSubtitle)

        fun bind(item: LauncherListItem.SettingRow) {
            iconView.setImageResource(item.iconRes)
            titleView.text = item.title
            subtitleView.text = item.subtitle
            itemView.setOnClickListener { onSettingClick(item.action) }
        }
    }

    companion object {
        private const val TYPE_CLOCK = 0
        private const val TYPE_SECTION = 1
        private const val TYPE_APP = 2
        private const val TYPE_HINT = 3
        private const val TYPE_SETTING = 4
    }
}
