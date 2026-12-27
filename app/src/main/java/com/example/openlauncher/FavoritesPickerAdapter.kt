package com.example.openlauncher

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.checkbox.MaterialCheckBox
import java.util.Collections

sealed class PickerListItem {
    data class Header(val title: String) : PickerListItem()
    data class FavoriteApp(val app: AppEntry) : PickerListItem()
    data class OtherApp(val app: AppEntry) : PickerListItem()
}

class FavoritesPickerAdapter(
    private val onToggleApp: (AppEntry, Boolean) -> Unit,
    private val onStartDrag: (RecyclerView.ViewHolder) -> Unit,
    private val onSwapFavorites: (String, String) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val items = mutableListOf<PickerListItem>()
    private var appearance: AppearanceConfig = AppearanceConfig()

    fun setAppearance(config: AppearanceConfig) {
        appearance = config
        notifyDataSetChanged()
    }

    fun submitItems(newItems: List<PickerListItem>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    fun isDraggable(position: Int): Boolean {
        return items.getOrNull(position) is PickerListItem.FavoriteApp
    }

    fun swapItems(fromPosition: Int, toPosition: Int): Boolean {
        val fromItem = items.getOrNull(fromPosition) as? PickerListItem.FavoriteApp ?: return false
        val toItem = items.getOrNull(toPosition) as? PickerListItem.FavoriteApp ?: return false
        Collections.swap(items, fromPosition, toPosition)
        notifyItemMoved(fromPosition, toPosition)
        onSwapFavorites(fromItem.app.componentKey, toItem.app.componentKey)
        return true
    }

    override fun getItemCount(): Int = items.size

    override fun getItemViewType(position: Int): Int = when (items[position]) {
        is PickerListItem.Header -> TYPE_HEADER
        is PickerListItem.FavoriteApp -> TYPE_FAVORITE
        is PickerListItem.OtherApp -> TYPE_OTHER
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_HEADER -> HeaderViewHolder(
                inflater.inflate(R.layout.item_picker_header, parent, false)
            )

            TYPE_FAVORITE, TYPE_OTHER -> AppPickerViewHolder(
                inflater.inflate(R.layout.item_picker_app, parent, false)
            )

            else -> throw IllegalArgumentException("Unknown viewType: $viewType")
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = items[position]) {
            is PickerListItem.Header -> (holder as HeaderViewHolder).bind(item.title, appearance)
            is PickerListItem.FavoriteApp -> (holder as AppPickerViewHolder).bind(item.app, true, appearance)
            is PickerListItem.OtherApp -> (holder as AppPickerViewHolder).bind(item.app, false, appearance)
        }
    }

    private class HeaderViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val headerText: TextView = view.findViewById(R.id.pickerHeaderText)

        fun bind(title: String, config: AppearanceConfig) {
            headerText.text = title
            headerText.setTextColor(config.secondaryTextColor)
        }
    }

    private inner class AppPickerViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val iconView: ImageView = view.findViewById(R.id.pickerAppIcon)
        private val labelView: TextView = view.findViewById(R.id.pickerAppLabel)
        private val checkBox: MaterialCheckBox = view.findViewById(R.id.pickerCheckBox)
        private val density = view.resources.displayMetrics.density

        @SuppressLint("ClickableViewAccessibility")
        fun bind(app: AppEntry, isFavorite: Boolean, config: AppearanceConfig) {
            IconStyler.apply(iconView, app.icon, config)
            labelView.text = app.label
            labelView.textSize = config.textSizeSp
            labelView.setTextColor(config.primaryTextColor)

            val checkStates = arrayOf(
                intArrayOf(android.R.attr.state_checked),
                intArrayOf()
            )
            checkBox.buttonTintList = ColorStateList(
                checkStates,
                intArrayOf(config.accentColor, config.secondaryTextColor)
            )
            checkBox.setOnCheckedChangeListener(null)
            checkBox.isChecked = isFavorite
            checkBox.setOnClickListener {
                onToggleApp(app, !isFavorite)
            }

            if (isFavorite) {
                val cardBg = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 16f * density
                    setColor(config.surfaceColor)
                    setStroke((1f * density).toInt(), config.borderColor)
                }
                setBackgroundDrawablePreservingPadding(itemView, cardBg)
                // Whole favorite row drags to reorder; only the checkbox removes from favorites.
                itemView.setOnClickListener(null)
                itemView.isClickable = false
                itemView.setOnTouchListener { _, event ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        onStartDrag(this)
                        true
                    } else {
                        false
                    }
                }
            } else {
                setBackgroundResourcePreservingPadding(itemView, R.drawable.bg_launcher_row)
                itemView.setOnTouchListener(null)
                itemView.isClickable = true
                itemView.setOnClickListener {
                    onToggleApp(app, true)
                }
            }
        }

        private fun setBackgroundDrawablePreservingPadding(view: View, drawable: GradientDrawable) {
            val left = view.paddingLeft
            val top = view.paddingTop
            val right = view.paddingRight
            val bottom = view.paddingBottom
            view.background = drawable
            view.setPadding(left, top, right, bottom)
        }

        private fun setBackgroundResourcePreservingPadding(view: View, drawableRes: Int) {
            val left = view.paddingLeft
            val top = view.paddingTop
            val right = view.paddingRight
            val bottom = view.paddingBottom
            view.setBackgroundResource(drawableRes)
            view.setPadding(left, top, right, bottom)
        }
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_FAVORITE = 1
        private const val TYPE_OTHER = 2
    }
}
