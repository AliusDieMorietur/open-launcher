package com.example.openlauncher

import android.appwidget.AppWidgetManager
import android.content.Context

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

    fun load(): BottomWidgetSelection {
        val type = BottomWidgetType.fromKey(prefs.getString(KEY_TYPE, BottomWidgetType.NONE.key))
        val id = prefs.getInt(KEY_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val provider = prefs.getString(KEY_PROVIDER, null)
        return if (type == BottomWidgetType.APP_WIDGET && id == AppWidgetManager.INVALID_APPWIDGET_ID) {
            BottomWidgetSelection(BottomWidgetType.NONE)
        } else {
            BottomWidgetSelection(type = type, appWidgetId = id, providerKey = provider)
        }
    }

    fun save(selection: BottomWidgetSelection) {
        prefs.edit()
            .putString(KEY_TYPE, selection.type.key)
            .putInt(KEY_WIDGET_ID, selection.appWidgetId)
            .putString(KEY_PROVIDER, selection.providerKey)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "open_launcher_prefs"
        private const val KEY_TYPE = "bottom_widget_type"
        private const val KEY_WIDGET_ID = "bottom_widget_id"
        private const val KEY_PROVIDER = "bottom_widget_provider"
    }
}
