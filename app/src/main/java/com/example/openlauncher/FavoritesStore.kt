package com.example.openlauncher

import android.content.Context

class FavoritesStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getFavoriteKeys(availableApps: List<AppEntry>): List<String> {
        val initialized = prefs.getBoolean(KEY_INITIALIZED, false)
        if (!initialized && availableApps.isNotEmpty()) {
            val seeded = seedDefaultFavorites(availableApps)
            saveFavoriteKeys(seeded)
            return seeded
        }
        val raw = prefs.getString(KEY_FAVORITES, "").orEmpty()
        if (raw.isBlank()) return emptyList()
        val availableSet = availableApps.mapTo(HashSet()) { it.componentKey }
        return raw.split(SEPARATOR)
            .filter { it.isNotBlank() && it in availableSet }
    }

    fun isFavorite(componentKey: String, availableApps: List<AppEntry>): Boolean {
        return componentKey in getFavoriteKeys(availableApps)
    }

    fun toggleFavorite(componentKey: String, availableApps: List<AppEntry>): Boolean {
        val current = getFavoriteKeys(availableApps).toMutableList()
        val added = if (componentKey in current) {
            current.remove(componentKey)
            false
        } else {
            current.add(componentKey)
            true
        }
        saveFavoriteKeys(current)
        return added
    }

    fun moveFavorite(componentKey: String, delta: Int, availableApps: List<AppEntry>): Boolean {
        val current = getFavoriteKeys(availableApps).toMutableList()
        val index = current.indexOf(componentKey)
        if (index == -1) return false
        val target = index + delta
        if (target !in current.indices) return false
        current.removeAt(index)
        current.add(target, componentKey)
        saveFavoriteKeys(current)
        return true
    }

    fun setFavoriteKeys(keys: List<String>) {
        saveFavoriteKeys(keys.distinct())
    }

    private fun saveFavoriteKeys(keys: List<String>) {
        prefs.edit()
            .putBoolean(KEY_INITIALIZED, true)
            .putString(KEY_FAVORITES, keys.joinToString(SEPARATOR))
            .apply()
    }

    private fun seedDefaultFavorites(availableApps: List<AppEntry>): List<String> {
        val preferredSubstrings = listOf(
            "dialer", "phone", "messaging", "messages", "whatsapp", "telegram",
            "chrome", "firefox", "browser", "camera", "photos", "gallery",
            "youtube", "spotify", "gmail", "instagram"
        )
        val picked = LinkedHashSet<String>()
        for (keyword in preferredSubstrings) {
            if (picked.size >= DEFAULT_SEED_COUNT) break
            val match = availableApps.firstOrNull { app ->
                app.componentKey !in picked && (
                    app.packageName.contains(keyword, ignoreCase = true) ||
                        app.label.contains(keyword, ignoreCase = true)
                    )
            }
            if (match != null) {
                picked.add(match.componentKey)
            }
        }
        for (app in availableApps) {
            if (picked.size >= DEFAULT_SEED_COUNT) break
            picked.add(app.componentKey)
        }
        return picked.toList()
    }

    companion object {
        private const val PREFS_NAME = "open_launcher_prefs"
        private const val KEY_INITIALIZED = "favorites_initialized"
        private const val KEY_FAVORITES = "favorite_component_keys"
        private const val SEPARATOR = "\n"
        private const val DEFAULT_SEED_COUNT = 6
    }
}
