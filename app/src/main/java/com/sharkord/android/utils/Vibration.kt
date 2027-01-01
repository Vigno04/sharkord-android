package com.sharkord.android.utils

import android.content.Context
import android.os.VibratorManager
import androidx.core.content.getSystemService

/** Plays the short vibration used for call and recording feedback. */
internal fun Context.vibrateBriefly() {
    val vibrator = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
        getSystemService<VibratorManager>()?.defaultVibrator
    } else {
        getSystemService<android.os.Vibrator>()
    }
    vibrator?.vibrate(android.os.VibrationEffect.createOneShot(50, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
}
