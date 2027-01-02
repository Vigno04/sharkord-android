package com.sharkord.android.ui.home.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalLocale

/**
 * Formats playback and recording times as minutes and two-digit seconds.
 *
 * @param totalSeconds Elapsed time or duration in seconds. Negative values display as zero.
 */
@Composable
@ReadOnlyComposable
internal fun formatMediaTime(totalSeconds: Long): String {
    val seconds = totalSeconds.coerceAtLeast(0L)
    // %d uses the app locale's digits, including zero padding.
    // 187 seconds: ja-JP and en-US "3:07", ar-EG "٣:٠٧", fa-IR "۳:۰۷".
    return "%d:%02d".format(LocalLocale.current.platformLocale, seconds / 60, seconds % 60)
}
