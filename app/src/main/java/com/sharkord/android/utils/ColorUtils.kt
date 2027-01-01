package com.sharkord.android.utils

import androidx.compose.ui.graphics.Color
import androidx.core.graphics.get
import androidx.core.graphics.scale
import androidx.core.graphics.toColorInt

object ColorUtils {
    /**
     * Normalizes a hex color to match the server's HEX_COLOR_REGEX:
     * `^#([A-Fa-f0-9]{6}|[A-Fa-f0-9]{3})$`
     */
    fun normalizeHexColor(color: String?, defaultColor: String = "#FFFFFF"): String {
        if (color.isNullOrBlank()) return defaultColor
        val trimmed = color.trim().removePrefix("#")
        return when {
            trimmed.length == 3 && trimmed.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' } ->
                "#${trimmed.uppercase()}"
            trimmed.length == 6 && trimmed.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' } ->
                "#${trimmed.uppercase()}"
            trimmed.length == 8 && trimmed.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' } ->
                "#${trimmed.substring(2).uppercase()}" // strip alpha (ARGB)
            else -> defaultColor
        }
    }

    /**
     * Safely parses a hex color string into a Compose Color, returning null on failure.
     */
    fun parseColorOrNull(colorHex: String?): Color? {
        if (colorHex.isNullOrBlank()) return null
        val clean = colorHex.trim()
        val hex = if (clean.startsWith("#")) clean else "#$clean"
        return try {
            Color(hex.toColorInt())
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Extracts a dominant vibrant color from a [android.graphics.Bitmap] for subtle
     * ambient UI accents (e.g. server logo glow). Returns null if the image is
     * mostly monochrome/achromatic.
     */
    fun extractDominantColor(bitmap: android.graphics.Bitmap): Color? {
        return try {
            val scaled = bitmap.scale(24, 24, filter = true)
            val hsv = FloatArray(3)
            val bucketWeight = FloatArray(18)
            val bucketR = FloatArray(18)
            val bucketG = FloatArray(18)
            val bucketB = FloatArray(18)

            for (y in 0 until scaled.height) {
                for (x in 0 until scaled.width) {
                    val pixel = scaled[x, y]
                    val alpha = android.graphics.Color.alpha(pixel)
                    if (alpha < 128) continue
                    android.graphics.Color.colorToHSV(pixel, hsv)
                    val sat = hsv[1]
                    val value = hsv[2]
                    if (sat < 0.22f || value < 0.18f || value > 0.96f) continue

                    val bucket = ((hsv[0] / 20f).toInt()).coerceIn(0, 17)
                    val weight = sat * (1f - kotlin.math.abs(value - 0.6f))
                    bucketWeight[bucket] += weight
                    bucketR[bucket] += android.graphics.Color.red(pixel) * weight
                    bucketG[bucket] += android.graphics.Color.green(pixel) * weight
                    bucketB[bucket] += android.graphics.Color.blue(pixel) * weight
                }
            }

            if (scaled !== bitmap) scaled.recycle()

            var bestBucket = -1
            var maxWeight = 0f
            for (i in bucketWeight.indices) {
                if (bucketWeight[i] > maxWeight) {
                    maxWeight = bucketWeight[i]
                    bestBucket = i
                }
            }
            if (bestBucket == -1 || maxWeight < 0.5f) return null

            val r = (bucketR[bestBucket] / maxWeight).toInt().coerceIn(0, 255)
            val g = (bucketG[bestBucket] / maxWeight).toInt().coerceIn(0, 255)
            val b = (bucketB[bestBucket] / maxWeight).toInt().coerceIn(0, 255)
            Color(r, g, b)
        } catch (_: Exception) {
            null
        }
    }
}
