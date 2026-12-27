package com.example.openlauncher

import android.appwidget.AppWidgetManager
import android.content.Context

enum class WidgetSlot {
    BOTTOM,
    UNDER_CLOCK
}

enum class BottomWidgetType(val key: String) {
    NONE("none"),
    SEARCH_BAR("search_bar"),
    APP_WIDGET("app_widget");

    companion object {
        fun fromKey(key: String?): BottomWidgetType =
            entries.firstOrNull { it.key == key } ?: NONE
    }
}

data class BottomWidgetSelection(
    val type: BottomWidgetType = BottomWidgetType.NONE,
    val appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID,
    val providerKey: String? = null
)

class BottomWidgetStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(slot: WidgetSlot = WidgetSlot.BOTTOM): BottomWidgetSelection {
        val prefix = keyPrefix(slot)
        val type = BottomWidgetType.fromKey(prefs.getString("${prefix}_type", BottomWidgetType.NONE.key))
        val id = prefs.getInt("${prefix}_id", AppWidgetManager.INVALID_APPWIDGET_ID)
        val provider = prefs.getString("${prefix}_provider", null)
        return if (type == BottomWidgetType.APP_WIDGET && id == AppWidgetManager.INVALID_APPWIDGET_ID) {
            BottomWidgetSelection(BottomWidgetType.NONE)
        } else {
            BottomWidgetSelection(type = type, appWidgetId = id, providerKey = provider)
        }
    }

    fun save(slot: WidgetSlot, selection: BottomWidgetSelection) {
        val prefix = keyPrefix(slot)
        prefs.edit()
            .putString("${prefix}_type", selection.type.key)
            .putInt("${prefix}_id", selection.appWidgetId)
            .putString("${prefix}_provider", selection.providerKey)
            .apply()
    }

    private fun keyPrefix(slot: WidgetSlot): String = when (slot) {
        WidgetSlot.BOTTOM -> "bottom_widget"
        WidgetSlot.UNDER_CLOCK -> "clock_widget"
    }

    companion object {
        private const val PREFS_NAME = "open_launcher_prefs"
    }
}
