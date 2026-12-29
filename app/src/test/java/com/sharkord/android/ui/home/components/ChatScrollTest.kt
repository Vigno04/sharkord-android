package com.sharkord.android.ui.home.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatScrollTest {
    @Test
    fun followsFromTheEndBeforeATallMessageArrives() {
        assertTrue(shouldFollowChatEnd(canScrollForward = false, followingEnd = false, scrollingBack = false))
    }

    @Test
    fun readingPartOfTheLastMessageDoesNotCountAsTheEnd() {
        assertFalse(shouldFollowChatEnd(canScrollForward = true, followingEnd = false, scrollingBack = false))
    }

    @Test
    fun anotherArrivalDuringTheAnimationKeepsFollowing() {
        assertTrue(shouldFollowChatEnd(canScrollForward = true, followingEnd = true, scrollingBack = false))
    }

    @Test
    fun scrollingBackOverridesPendingFollow() {
        assertFalse(shouldFollowChatEnd(canScrollForward = true, followingEnd = true, scrollingBack = true))
    }

    private val end = ChatEndLayout(80, 480, 900, mapOf(71 to 200, 72 to 100))

    @Test
    fun followsGrowthAcrossAnimationFrames() {
        val middle = end.copy(rowHeights = mapOf(71 to 210, 72 to 100))
        val final = end.copy(rowHeights = mapOf(71 to 290, 72 to 100))
        assertTrue(middle.grewSince(end))
        assertTrue(final.grewSince(middle))
        assertFalse(middle.grewSince(final))
    }

    @Test
    fun ignoresNewRowsHistoryLoadsAndViewportChanges() {
        assertFalse(end.copy(rowHeights = mapOf(70 to 500, 71 to 200)).grewSince(end))
        val larger = end.copy(rowHeights = mapOf(71 to 300))
        assertFalse(larger.copy(itemCount = 100).grewSince(end))
        assertFalse(larger.copy(viewportHeight = 600).grewSince(end))
        assertFalse(larger.copy(viewportWidth = 320).grewSince(end))
    }

    @Test
    fun countsNewMessagesAfterPreviousLastId() {
        assertEquals(2, countNewMessages(listOf(10, 11, 12, 13), previousLastId = 11))
        assertEquals(0, countNewMessages(listOf(10, 11), previousLastId = 11))
    }

    @Test
    fun handlesDeletedLastMessageWithAndWithoutSimultaneousArrival() {
        assertEquals(0, countNewMessages(listOf(10, 11), previousLastId = 12))
        assertEquals(1, countNewMessages(listOf(10, 11, 13), previousLastId = 12))
        assertEquals(2, countNewMessages(listOf(10, 11, 13, 14), previousLastId = 12))
    }
}
