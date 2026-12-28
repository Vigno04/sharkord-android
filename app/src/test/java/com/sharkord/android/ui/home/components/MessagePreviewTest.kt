package com.sharkord.android.ui.home.components

import com.sharkord.android.data.model.MessageMetadata
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessagePreviewTest {
    private val card = MessageMetadata(kind = "open_graph", url = "https://example.org", title = "X")

    @Test
    fun hidesSingleCharacterTitle() {
        assertFalse(card.shouldShowPreview())
    }

    @Test
    fun hidesEmptyCardsAndTrimsBothLabels() {
        assertFalse(card.copy(title = null).shouldShowPreview())
        assertFalse(card.copy(title = " A ", siteName = " 字 ", description = " ", images = listOf("")).shouldShowPreview())
    }

    @Test
    fun imageAloneKeepsCardVisible() {
        assertTrue(card.copy(images = listOf(" ", "https://example.org/image.png")).shouldShowPreview())
    }

    @Test
    fun descriptionAloneKeepsCardVisible() {
        assertTrue(card.copy(description = "a").shouldShowPreview())
    }

    @Test
    fun twoCharacterTitleAloneKeepsCardVisible() {
        assertTrue(card.copy(title = "AB").shouldShowPreview())
    }

    @Test
    fun twoCharacterSiteNameAloneKeepsCardVisible() {
        assertTrue(card.copy(siteName = "AB").shouldShowPreview())
    }

    @Test
    fun fallbackCardsFollowTheSameRule() {
        val fallback = card.copy(kind = "fallback")
        assertFalse(fallback.shouldShowPreview())
        assertTrue(fallback.copy(siteName = "AB").shouldShowPreview())
    }

    @Test
    fun directImagesRemainVisibleWithoutThumbnails() {
        assertTrue(card.copy(mediaType = "image").shouldShowPreview())
        assertTrue(card.copy(kind = "media", mediaType = "image").shouldShowPreview())
        assertFalse(card.copy(kind = "media", mediaType = "video", title = "Video").shouldShowPreview())
    }
}
