package com.example.openlauncher

import android.appwidget.AppWidgetProviderInfo
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.recyclerview.widget.RecyclerView

data class InstalledWidgetEntry(
    val providerInfo: AppWidgetProviderInfo,
    val providerKey: String,
    val widgetLabel: String,
    val appName: String,
    val sizeLabel: String,
    val icon: Drawable?
)

sealed class WidgetPickerRow {
    data class Header(val title: String) : WidgetPickerRow()

    data class BuiltInOption(
        val type: BottomWidgetType,
        val title: String,
        val subtitle: String,
        @param:DrawableRes val iconRes: Int,
        val isSelected: Boolean
    ) : WidgetPickerRow()

    data class AppWidgetOption(
        val entry: InstalledWidgetEntry,
        val isSelected: Boolean
    ) : WidgetPickerRow()
}

class WidgetPickerAdapter(
    private val onSelectBuiltIn: (BottomWidgetType) -> Unit,
    private val onSelectAppWidget: (InstalledWidgetEntry) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val items = mutableListOf<WidgetPickerRow>()
    private var appearance: AppearanceConfig = AppearanceConfig()

    fun setAppearance(config: AppearanceConfig) {
        appearance = config
        notifyDataSetChanged()
    }

    fun submitItems(newItems: List<WidgetPickerRow>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = items.size

    override fun getItemViewType(position: Int): Int = when (items[position]) {
        is WidgetPickerRow.Header -> TYPE_HEADER
        is WidgetPickerRow.BuiltInOption -> TYPE_BUILTIN
        is WidgetPickerRow.AppWidgetOption -> TYPE_APP_WIDGET
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_HEADER -> HeaderViewHolder(
                inflater.inflate(R.layout.item_picker_header, parent, false)
            )

            TYPE_BUILTIN, TYPE_APP_WIDGET -> OptionViewHolder(
                inflater.inflate(R.layout.item_widget_option, parent, false)
            )

            else -> throw IllegalArgumentException("Unknown viewType: $viewType")
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = items[position]) {
            is WidgetPickerRow.Header -> (holder as HeaderViewHolder).bind(item.title, appearance)
            is WidgetPickerRow.BuiltInOption -> (holder as OptionViewHolder).bindBuiltIn(item, appearance)
            is WidgetPickerRow.AppWidgetOption -> (holder as OptionViewHolder).bindAppWidget(item, appearance)
        }
    }

    private class HeaderViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val headerText: TextView = view.findViewById(R.id.pickerHeaderText)

        fun bind(title: String, config: AppearanceConfig) {
            headerText.text = title
            headerText.setTextColor(config.secondaryTextColor)
        }
    }

    private inner class OptionViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val iconView: ImageView = view.findViewById(R.id.widgetOptionIcon)
        private val titleView: TextView = view.findViewById(R.id.widgetOptionTitle)
        private val subtitleView: TextView = view.findViewById(R.id.widgetOptionSubtitle)
        private val checkView: ImageView = view.findViewById(R.id.widgetOptionCheck)
        private val density = view.resources.displayMetrics.density

        fun bindBuiltIn(item: WidgetPickerRow.BuiltInOption, config: AppearanceConfig) {
            styleCard(item.isSelected, config)
            val pad = (10f * density).toInt()
            iconView.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(config.elevatedColor)
            }
            iconView.setPadding(pad, pad, pad, pad)
            iconView.setImageResource(item.iconRes)
            iconView.setColorFilter(config.primaryTextColor)

            titleView.text = item.title
            titleView.setTextColor(config.primaryTextColor)
            subtitleView.text = item.subtitle
            subtitleView.setTextColor(config.secondaryTextColor)
            bindCheck(item.isSelected, config)

            itemView.setOnClickListener { onSelectBuiltIn(item.type) }
        }

        fun bindAppWidget(item: WidgetPickerRow.AppWidgetOption, config: AppearanceConfig) {
            styleCard(item.isSelected, config)
            iconView.background = null
            iconView.setPadding(0, 0, 0, 0)
            iconView.clearColorFilter()
            if (item.entry.icon != null) {
                IconStyler.apply(iconView, item.entry.icon, config)
            } else {
                val pad = (10f * density).toInt()
                iconView.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(config.elevatedColor)
                }
                iconView.setPadding(pad, pad, pad, pad)
                iconView.setImageResource(R.drawable.ic_widgets)
                iconView.setColorFilter(config.primaryTextColor)
            }

            titleView.text = item.entry.widgetLabel
            titleView.setTextColor(config.primaryTextColor)
            subtitleView.text = "${item.entry.appName} · ${item.entry.sizeLabel}"
            subtitleView.setTextColor(config.secondaryTextColor)
            bindCheck(item.isSelected, config)

            itemView.setOnClickListener { onSelectAppWidget(item.entry) }
        }

        private fun styleCard(isSelected: Boolean, config: AppearanceConfig) {
            val left = itemView.paddingLeft
            val top = itemView.paddingTop
            val right = itemView.paddingRight
            val bottom = itemView.paddingBottom
            itemView.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 16f * density
                setColor(config.surfaceColor)
                setStroke(
                    (1f * density).toInt(),
                    if (isSelected) config.accentColor else config.borderColor
                )
            }
            itemView.setPadding(left, top, right, bottom)
        }

        private fun bindCheck(isSelected: Boolean, config: AppearanceConfig) {
            if (isSelected) {
                checkView.visibility = View.VISIBLE
                checkView.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(config.accentColor)
                }
                checkView.setColorFilter(config.onAccentColor)
            } else {
                checkView.visibility = View.GONE
            }
        }
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_BUILTIN = 1
        private const val TYPE_APP_WIDGET = 2
    }
}
