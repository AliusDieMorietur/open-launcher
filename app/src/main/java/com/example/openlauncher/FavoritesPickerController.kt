package com.example.openlauncher

import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import java.util.Collections

class FavoritesPickerController(
    private val overlayRoot: View,
    private val onApply: (List<String>) -> Unit,
    private val onCancel: () -> Unit
) {

    private val titleText: TextView = overlayRoot.findViewById(R.id.pickerTitleText)
    private val searchInput: EditText = overlayRoot.findViewById(R.id.pickerSearchInput)
    private val searchClear: ImageButton = overlayRoot.findViewById(R.id.pickerSearchClear)
    private val emptyText: TextView = overlayRoot.findViewById(R.id.pickerEmptyText)
    private val recyclerView: RecyclerView = overlayRoot.findViewById(R.id.pickerList)
    private val bottomBar: View = overlayRoot.findViewById(R.id.pickerBottomBar)
    private val cancelButton: MaterialButton = overlayRoot.findViewById(R.id.pickerCancelButton)
    private val applyButton: MaterialButton = overlayRoot.findViewById(R.id.pickerApplyButton)

    private val baseBottomBarPadding = bottomBar.paddingBottom
    private val baseRecyclerBottomPadding = recyclerView.paddingBottom
    private val density = overlayRoot.resources.displayMetrics.density

    private var appearance: AppearanceConfig = AppearanceConfig()
    private var allApps: List<AppEntry> = emptyList()
    private val draftFavorites = mutableListOf<String>()

    private lateinit var itemTouchHelper: ItemTouchHelper
    private val adapter = FavoritesPickerAdapter(
        onToggleApp = ::handleToggleApp,
        onStartDrag = { holder ->
            hideKeyboard()
            itemTouchHelper.startDrag(holder)
        },
        onSwapFavorites = ::handleSwapFavorites
    )

    init {
        recyclerView.layoutManager = LinearLayoutManager(overlayRoot.context)
        recyclerView.adapter = adapter

        itemTouchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN,
            0
        ) {
            override fun getDragDirs(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder
            ): Int {
                return if (adapter.isDraggable(viewHolder.bindingAdapterPosition)) {
                    ItemTouchHelper.UP or ItemTouchHelper.DOWN
                } else {
                    0
                }
            }

            override fun isLongPressDragEnabled(): Boolean = true

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val from = viewHolder.bindingAdapterPosition
                val to = target.bindingAdapterPosition
                if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION) return false
                val swapped = adapter.swapItems(from, to)
                if (swapped) {
                    recyclerView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
                return swapped
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit

            override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(viewHolder, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder != null) {
                    val dragBg = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = 16f * density
                        setColor(appearance.elevatedColor)
                        setStroke((1f * density).toInt(), appearance.accentColor)
                    }
                    setBackgroundDrawablePreservingPadding(viewHolder.itemView, dragBg)
                    viewHolder.itemView.animate().scaleX(1.01f).scaleY(1.01f).setDuration(100L).start()
                    viewHolder.itemView.elevation = 6f * density
                }
            }

            override fun clearView(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder
            ) {
                super.clearView(recyclerView, viewHolder)
                if (adapter.isDraggable(viewHolder.bindingAdapterPosition)) {
                    val restingBg = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = 16f * density
                        setColor(appearance.surfaceColor)
                        setStroke((1f * density).toInt(), appearance.borderColor)
                    }
                    setBackgroundDrawablePreservingPadding(viewHolder.itemView, restingBg)
                } else {
                    setBackgroundPreservingPadding(viewHolder.itemView, R.drawable.bg_launcher_row)
                }
                viewHolder.itemView.animate().scaleX(1f).scaleY(1f).setDuration(100L).start()
                viewHolder.itemView.elevation = 0f
            }
        })
        itemTouchHelper.attachToRecyclerView(recyclerView)

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val query = s?.toString().orEmpty()
                searchClear.visibility = if (query.isNotEmpty()) View.VISIBLE else View.GONE
                rebuildList(query)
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

        cancelButton.setOnClickListener {
            hideKeyboard()
            onCancel()
        }

        applyButton.setOnClickListener {
            hideKeyboard()
            onApply(draftFavorites.toList())
        }
    }

    fun applyAppearance(config: AppearanceConfig) {
        appearance = config
        overlayRoot.setBackgroundColor(config.backgroundColor)
        titleText.setTextColor(config.primaryTextColor)
        searchInput.setTextColor(config.primaryTextColor)
        searchInput.setHintTextColor(config.disabledTextColor)
        emptyText.setTextColor(config.secondaryTextColor)

        applyButton.backgroundTintList = ColorStateList.valueOf(config.accentColor)
        applyButton.setTextColor(config.onAccentColor)
        cancelButton.setTextColor(config.secondaryTextColor)

        adapter.setAppearance(config)
    }

    fun open(installedApps: List<AppEntry>, currentFavoriteKeys: List<String>) {
        allApps = installedApps
        draftFavorites.clear()
        draftFavorites.addAll(currentFavoriteKeys)
        searchInput.text?.clear()
        rebuildList("")
        recyclerView.scrollToPosition(0)
    }

    fun updateInsets(left: Int, top: Int, right: Int, bottom: Int, imeBottom: Int) {
        val bottomInset = maxOf(bottom, imeBottom)
        overlayRoot.setPadding(left, top, right, 0)
        recyclerView.setPadding(
            recyclerView.paddingLeft,
            recyclerView.paddingTop,
            recyclerView.paddingRight,
            baseRecyclerBottomPadding + bottomInset
        )
        bottomBar.setPadding(
            bottomBar.paddingLeft,
            bottomBar.paddingTop,
            bottomBar.paddingRight,
            baseBottomBarPadding + bottomInset
        )
    }

    fun hideKeyboard() {
        val imm = overlayRoot.context.getSystemService(InputMethodManager::class.java)
        imm?.hideSoftInputFromWindow(searchInput.windowToken, 0)
        searchInput.clearFocus()
    }

    private fun handleToggleApp(app: AppEntry, shouldBeFavorite: Boolean) {
        if (shouldBeFavorite) {
            if (app.componentKey !in draftFavorites) {
                draftFavorites.add(app.componentKey)
            }
        } else {
            draftFavorites.remove(app.componentKey)
        }
        rebuildList(searchInput.text?.toString().orEmpty())
    }

    private fun handleSwapFavorites(firstKey: String, secondKey: String) {
        val firstIndex = draftFavorites.indexOf(firstKey)
        val secondIndex = draftFavorites.indexOf(secondKey)
        if (firstIndex != -1 && secondIndex != -1) {
            Collections.swap(draftFavorites, firstIndex, secondIndex)
        }
    }

    private fun rebuildList(query: String) {
        val context = overlayRoot.context
        val appsByKey = allApps.associateBy { it.componentKey }
        val favoriteApps = draftFavorites.mapNotNull { appsByKey[it] }
        val favoriteKeySet = draftFavorites.toHashSet()
        val otherApps = allApps.filter { it.componentKey !in favoriteKeySet }

        val filteredFavorites = AppSearchFilter.filter(favoriteApps, query)
        val filteredOthers = AppSearchFilter.filter(otherApps, query)

        val rows = mutableListOf<PickerListItem>()
        if (filteredFavorites.isNotEmpty()) {
            rows.add(
                PickerListItem.Header(
                    context.getString(R.string.favorites_picker_section_favorites, draftFavorites.size)
                )
            )
            for (fav in filteredFavorites) {
                rows.add(PickerListItem.FavoriteApp(fav))
            }
        }
        if (filteredOthers.isNotEmpty()) {
            rows.add(
                PickerListItem.Header(
                    context.getString(R.string.favorites_picker_section_other)
                )
            )
            for (other in filteredOthers) {
                rows.add(PickerListItem.OtherApp(other))
            }
        }

        emptyText.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        adapter.submitItems(rows)
    }

    private fun setBackgroundDrawablePreservingPadding(view: View, drawable: GradientDrawable) {
        val left = view.paddingLeft
        val top = view.paddingTop
        val right = view.paddingRight
        val bottom = view.paddingBottom
        view.background = drawable
        view.setPadding(left, top, right, bottom)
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
