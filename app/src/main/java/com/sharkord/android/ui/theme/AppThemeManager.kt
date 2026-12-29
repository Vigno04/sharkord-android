package com.sharkord.android.ui.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.ui.graphics.Color
import com.sharkord.android.utils.ColorUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Stores and exposes the user-selected app theme (accent) color.
 *
 * The selection is local to the device and persisted in the same preferences file
 * used by the other app-level settings, so it applies before the UI is first composed.
 */
object AppThemeManager {
    private const val PREFS_NAME = "SharkordSettings"
    private const val KEY_THEME_COLOR = "app_theme_color"

    private val _themeColor = MutableStateFlow(DEFAULT_THEME_COLOR_HEX)
    val themeColor: StateFlow<String> = _themeColor.asStateFlow()

    @Volatile
    private var prefs: SharedPreferences? = null
    @Volatile
    private var initialized = false

    fun initialize(context: Context) {
        val appContext = context.applicationContext
        val preferences = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = preferences
        if (!initialized) {
            initialized = true
            val saved = preferences.getString(KEY_THEME_COLOR, null)
            _themeColor.value = normalizeThemeColorHex(saved) ?: DEFAULT_THEME_COLOR_HEX
        }
    }

    /**
     * Normalizes a user-entered hex color to `#RRGGBB` and persists it.
     * Returns the normalized color, or null when the input is not a valid hex color.
     */
    fun setThemeColor(colorHex: String): String? {
        val normalized = normalizeThemeColorHex(colorHex) ?: return null
        _themeColor.value = normalized
        prefs?.edit()?.putString(KEY_THEME_COLOR, normalized)?.apply()
        return normalized
    }

    fun resetThemeColor(): String {
        return setThemeColor(DEFAULT_THEME_COLOR_HEX) ?: DEFAULT_THEME_COLOR_HEX
    }

    fun currentAccentColor(): Color =
        ColorUtils.parseColorOrNull(_themeColor.value) ?: DefaultAccentColor
}

/**
 * Accepts `#RGB`, `#RRGGBB` or `#AARRGGBB` (with or without the leading `#`)
 * and returns an uppercase `#RRGGBB` string, or null when invalid.
 */
fun normalizeThemeColorHex(input: String?): String? {
    if (input == null) return null
    val trimmed = input.trim()
    val raw = if (trimmed.startsWith("#")) trimmed.substring(1) else trimmed
    if (raw.isEmpty() || !raw.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }) return null
    val expanded = when (raw.length) {
        3 -> raw.map { "$it$it" }.joinToString("")
        6 -> raw
        8 -> raw.substring(2)
        else -> return null
    }
    return "#${expanded.uppercase()}"
}
