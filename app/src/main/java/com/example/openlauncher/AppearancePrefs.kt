package com.example.openlauncher

import android.content.Context
import android.graphics.Color

enum class SurfaceMode(val key: String) {
    LIGHT("light"),
    DARK("dark"),
    BLACK("black");

    companion object {
        fun fromKey(key: String?): SurfaceMode =
            entries.firstOrNull { it.key == key } ?: BLACK
    }
}

object AccentPalette {
    const val MINT = 0xFF80E8C0.toInt()

    val swatches: List<Int> = listOf(
        0xFFFF9E9E.toInt(), // Coral
        0xFFFFBE88.toInt(), // Peach
        0xFFFFE999.toInt(), // Butter
        MINT,               // Mint (default)
        0xFF94CCF8.toInt(), // Sky
        0xFFB6B0FA.toInt(), // Periwinkle
        0xFFD6A8F8.toInt()  // Lavender
    )
}

data class AppearanceConfig(
    val surfaceMode: SurfaceMode = SurfaceMode.BLACK,
    val accentColor: Int = AccentPalette.MINT,
    val monochromeIcons: Boolean = false,
    val showAlphabet: Boolean = true,
    val textSizeSp: Float = 17f,
    val hasBackgroundImage: Boolean = false
) {
    val isLight: Boolean
        get() = surfaceMode == SurfaceMode.LIGHT

    val homeTextPrimary: Int
        get() = if (hasBackgroundImage) 0xFFF5F5F5.toInt() else primaryTextColor

    val homeTextSecondary: Int
        get() = if (hasBackgroundImage) 0xD9F5F5F5.toInt() else secondaryTextColor

    val homeLightSystemBars: Boolean
        get() = !hasBackgroundImage && isLight

    val backgroundColor: Int
        get() = when (surfaceMode) {
            SurfaceMode.BLACK -> 0xFF000000.toInt()
            SurfaceMode.DARK -> 0xFF121214.toInt()
            SurfaceMode.LIGHT -> 0xFFF7F7F8.toInt()
        }

    val surfaceColor: Int
        get() = when (surfaceMode) {
            SurfaceMode.BLACK -> 0xFF141414.toInt()
            SurfaceMode.DARK -> 0xFF1C1C20.toInt()
            SurfaceMode.LIGHT -> 0xFFFFFFFF.toInt()
        }

    val elevatedColor: Int
        get() = when (surfaceMode) {
            SurfaceMode.BLACK -> 0xFF242424.toInt()
            SurfaceMode.DARK -> 0xFF2A2A30.toInt()
            SurfaceMode.LIGHT -> 0xFFECECF0.toInt()
        }

    val borderColor: Int
        get() = when (surfaceMode) {
            SurfaceMode.BLACK -> 0xFF333333.toInt()
            SurfaceMode.DARK -> 0xFF383840.toInt()
            SurfaceMode.LIGHT -> 0xFFDADAE0.toInt()
        }

    val primaryTextColor: Int
        get() = if (isLight) 0xFF141414.toInt() else 0xFFF5F5F5.toInt()

    val secondaryTextColor: Int
        get() = if (isLight) 0xFF5C5C64.toInt() else 0xFFA3A3A3.toInt()

    val disabledTextColor: Int
        get() = if (isLight) 0xFF9A9AA2.toInt() else 0xFF666666.toInt()

    val onAccentColor: Int
        get() = Color.BLACK

    val contourColor: Int
        get() = if (isLight) 0x22000000 else 0x26FFFFFF

    val dimOverlayColor: Int
        get() = if (isLight) 0xE6F7F7F8.toInt() else 0xE0000000.toInt()
}

class AppearanceStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): AppearanceConfig {
        val mode = SurfaceMode.fromKey(prefs.getString(KEY_SURFACE_MODE, SurfaceMode.BLACK.key))
        val accent = prefs.getInt(KEY_ACCENT_COLOR, AccentPalette.MINT)
        val mono = prefs.getBoolean(KEY_MONOCHROME_ICONS, false)
        val showAlpha = prefs.getBoolean(KEY_SHOW_ALPHABET, true)
        val textSize = prefs.getFloat(KEY_TEXT_SIZE_SP, 17f).coerceIn(14f, 22f)
        return AppearanceConfig(
            surfaceMode = mode,
            accentColor = accent,
            monochromeIcons = mono,
            showAlphabet = showAlpha,
            textSizeSp = textSize
        )
    }

    fun save(config: AppearanceConfig) {
        prefs.edit()
            .putString(KEY_SURFACE_MODE, config.surfaceMode.key)
            .putInt(KEY_ACCENT_COLOR, config.accentColor)
            .putBoolean(KEY_MONOCHROME_ICONS, config.monochromeIcons)
            .putBoolean(KEY_SHOW_ALPHABET, config.showAlphabet)
            .putFloat(KEY_TEXT_SIZE_SP, config.textSizeSp)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "open_launcher_prefs"
        private const val KEY_SURFACE_MODE = "appearance_surface_mode"
        private const val KEY_ACCENT_COLOR = "appearance_accent_color"
        private const val KEY_MONOCHROME_ICONS = "appearance_monochrome_icons"
        private const val KEY_SHOW_ALPHABET = "appearance_show_alphabet"
        private const val KEY_TEXT_SIZE_SP = "appearance_text_size_sp"
    }
}
