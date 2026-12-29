package com.sharkord.android

import com.sharkord.android.ui.theme.DEFAULT_THEME_COLOR_HEX
import com.sharkord.android.ui.theme.normalizeThemeColorHex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppThemeColorTest {

    @Test
    fun normalizeThemeColorHex_acceptsShortAndFullHex() {
        assertEquals("#AABBCC", normalizeThemeColorHex("#abc"))
        assertEquals("#5865F2", normalizeThemeColorHex("5865f2"))
        assertEquals("#5865F2", normalizeThemeColorHex("  #5865F2  "))
        assertEquals(DEFAULT_THEME_COLOR_HEX, normalizeThemeColorHex(DEFAULT_THEME_COLOR_HEX))
    }

    @Test
    fun normalizeThemeColorHex_stripsAlphaChannel() {
        assertEquals("#5865F2", normalizeThemeColorHex("#FF5865F2"))
        assertEquals("#5865F2", normalizeThemeColorHex("#cc5865f2"))
    }

    @Test
    fun normalizeThemeColorHex_rejectsInvalidValues() {
        assertNull(normalizeThemeColorHex(null))
        assertNull(normalizeThemeColorHex(""))
        assertNull(normalizeThemeColorHex("#"))
        assertNull(normalizeThemeColorHex("#12"))
        assertNull(normalizeThemeColorHex("#12345"))
        assertNull(normalizeThemeColorHex("#GGGGGG"))
        assertNull(normalizeThemeColorHex("not-a-color"))
    }
}
