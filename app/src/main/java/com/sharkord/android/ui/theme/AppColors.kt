package com.sharkord.android.ui.theme

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

val DefaultAccentColor: Color = Color(0xFF5865F2)
const val DEFAULT_THEME_COLOR_HEX = "#5865F2"

data class SharkordColors(
    val bgColor: Color,
    val cardColor: Color,
    val primaryText: Color,
    val foregroundText: Color,
    val accentColor: Color,
    val dividerColor: Color,
    val isLight: Boolean = false,
    val onAccentColor: Color = contrastOnColor(accentColor)
)

/**
 * Picks a readable foreground color (black or white) for the given background color.
 */
fun contrastOnColor(backgroundColor: Color): Color =
    if (backgroundColor.luminance() > 0.55f) Color(0xFF111111) else Color.White

fun darkSharkordColors(accentColor: Color = DefaultAccentColor): SharkordColors {
    val tinted = accentColor != DefaultAccentColor
    val baseBg = Color(0xFF1C1C1C)
    val baseCard = Color(0xFF2B2B2B)
    fun tint(base: Color, fraction: Float) = if (tinted) lerp(base, accentColor, fraction) else base
    return SharkordColors(
        bgColor = tint(baseBg, 0.08f),
        cardColor = tint(baseCard, 0.11f),
        primaryText = Color(0xFFE8E8E8),
        foregroundText = Color(0xFFFAFAFA),
        accentColor = accentColor,
        dividerColor = tint(baseCard, 0.18f)
    )
}

// light theme equivalents
fun lightSharkordColors(accentColor: Color = DefaultAccentColor): SharkordColors {
    val tinted = accentColor != DefaultAccentColor
    var baseBg = Color(0xFFF4F5F7)
    var baseCard = Color(0xFFFFFFFF)
    fun tint(base: Color, fraction: Float) = if (tinted) lerp(base, accentColor, fraction) else base
    return SharkordColors(
        bgColor = tint(baseBg, 0.07f),
        cardColor = tint(baseCard, 0.05f),
        primaryText = Color(0xFF313338),
        foregroundText = Color(0xFF060607),
        accentColor = accentColor,
        dividerColor = tint(Color(0xFFE3E5E8), 0.15f),
        isLight = true
    )
}

val LocalSharkordColors = compositionLocalOf { darkSharkordColors() }
