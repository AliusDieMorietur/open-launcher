package com.example.openlauncher

import android.annotation.SuppressLint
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
            is PickerListItem.Header -> (holder as HeaderViewHolder).bind(item.title)
            is PickerListItem.FavoriteApp -> (holder as AppPickerViewHolder).bind(item.app, isFavorite = true)
            is PickerListItem.OtherApp -> (holder as AppPickerViewHolder).bind(item.app, isFavorite = false)
        }
    }

    private class HeaderViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val headerText: TextView = view.findViewById(R.id.pickerHeaderText)

        fun bind(title: String) {
            headerText.text = title
        }
    }

    private inner class AppPickerViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val iconView: ImageView = view.findViewById(R.id.pickerAppIcon)
        private val labelView: TextView = view.findViewById(R.id.pickerAppLabel)
        private val checkBox: MaterialCheckBox = view.findViewById(R.id.pickerCheckBox)

        @SuppressLint("ClickableViewAccessibility")
        fun bind(app: AppEntry, isFavorite: Boolean) {
            iconView.setImageDrawable(app.icon)
            labelView.text = app.label

            checkBox.setOnCheckedChangeListener(null)
            checkBox.isChecked = isFavorite
            checkBox.setOnClickListener {
                onToggleApp(app, !isFavorite)
            }

            if (isFavorite) {
                setBackgroundPreservingPadding(itemView, R.drawable.bg_floating_card)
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
                setBackgroundPreservingPadding(itemView, R.drawable.bg_launcher_row)
                itemView.setOnTouchListener(null)
                itemView.isClickable = true
                itemView.setOnClickListener {
                    onToggleApp(app, true)
                }
            }
        }

        private fun setBackgroundPreservingPadding(view: View, drawableRes: Int) {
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
