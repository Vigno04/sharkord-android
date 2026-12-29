package com.sharkord.android.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import com.sharkord.android.utils.ColorUtils

private fun darkColorSchemeFor(colors: SharkordColors) = darkColorScheme(
    primary = colors.accentColor,
    onPrimary = colors.onAccentColor,
    primaryContainer = lerp(colors.cardColor, colors.accentColor, 0.35f),
    onPrimaryContainer = colors.foregroundText,
    secondary = PurpleGrey80,
    onSecondary = Color(0xFF111111),
    tertiary = colors.accentColor,
    onTertiary = colors.onAccentColor,
    background = colors.bgColor,
    onBackground = colors.primaryText,
    surface = colors.cardColor,
    onSurface = colors.foregroundText,
    surfaceVariant = colors.cardColor,
    onSurfaceVariant = colors.primaryText,
    outline = colors.dividerColor
)

private fun lightColorSchemeFor(colors: SharkordColors) = lightColorScheme(
    primary = colors.accentColor,
    onPrimary = colors.onAccentColor,
    primaryContainer = lerp(colors.cardColor, colors.accentColor, 0.18f),
    onPrimaryContainer = colors.foregroundText,
    secondary = Color(0xFF4E5058),
    onSecondary = Color.White,
    tertiary = colors.accentColor,
    onTertiary = colors.onAccentColor,
    background = colors.bgColor,
    onBackground = colors.primaryText,
    surface = colors.cardColor,
    onSurface = colors.foregroundText,
    surfaceVariant = colors.dividerColor,
    onSurfaceVariant = colors.primaryText,
    outline = colors.dividerColor
)

@Composable
fun SharkordTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // dynamic color is available on Android 12+
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val themeColorHex by AppThemeManager.themeColor.collectAsState()
    val accentColor = ColorUtils.parseColorOrNull(themeColorHex) ?: DefaultAccentColor

    val sharkordColors = if (darkTheme) darkSharkordColors(accentColor) else lightSharkordColors(accentColor)

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> darkColorSchemeFor(sharkordColors)
        else -> lightColorSchemeFor(sharkordColors)
    }

    androidx.compose.runtime.CompositionLocalProvider(
        LocalSharkordColors provides sharkordColors
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}

object SharkordTheme {
    val colors: SharkordColors
        @Composable
        get() = LocalSharkordColors.current
}
