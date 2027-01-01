package com.sharkord.android.ui.home.components

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onParent
import androidx.compose.ui.test.performTouchInput
import androidx.media3.common.Player
import androidx.test.platform.app.InstrumentationRegistry
import com.sharkord.android.data.network.SharkordClient
import com.sharkord.android.data.model.FileInfo
import com.sharkord.android.data.model.Message
import com.sharkord.android.ui.home.ViewerAttachment
import com.sharkord.android.ui.theme.SharkordTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class VideoThumbnailTest {
    @get:Rule val rule = createComposeRule()

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    @Test
    fun attachingInlinePlayerPreservesPausePositionAndRepeatMode() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val url = "https://viewer-test.invalid/paused.mp4"
        rule.runOnUiThread {
            SharkordClient.initialize(context)
            val viewer = SharedExoPlayerManager.getPlayer(context, url, autoPlay = true)
            try {
                assertTrue(viewer.playWhenReady)
                assertEquals(Player.REPEAT_MODE_OFF, viewer.repeatMode)
                viewer.repeatMode = Player.REPEAT_MODE_ONE
                viewer.pause()
                viewer.seekTo(4200L)
                val inline = SharedExoPlayerManager.getPlayer(context, url, autoPlay = true)
                try {
                    assertSame(viewer, inline)
                    assertFalse(inline.playWhenReady)
                    assertEquals(4200L, inline.currentPosition)
                    assertEquals(Player.REPEAT_MODE_ONE, inline.repeatMode)
                    inline.repeatMode = Player.REPEAT_MODE_OFF
                    assertEquals(Player.REPEAT_MODE_OFF, viewer.repeatMode)
                } finally {
                    SharedExoPlayerManager.releasePlayer(url, inline)
                }
            } finally {
                SharedExoPlayerManager.releasePlayer(url, viewer)
            }
        }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    @Test
    fun repeatOneIsolatedByVideoAndResetAfterLastRelease() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val firstUrl = "https://viewer-test.invalid/first.mp4"
        val otherUrl = "https://viewer-test.invalid/other.mp4"
        rule.runOnUiThread {
            SharkordClient.initialize(context)
            val first = SharedExoPlayerManager.getPlayer(context, firstUrl)
            try {
                first.repeatMode = Player.REPEAT_MODE_ONE
                val other = SharedExoPlayerManager.getPlayer(context, otherUrl)
                try {
                    assertEquals(Player.REPEAT_MODE_OFF, other.repeatMode)
                    assertEquals(Player.REPEAT_MODE_ONE, first.repeatMode)
                } finally {
                    SharedExoPlayerManager.releasePlayer(otherUrl, other)
                }
            } finally {
                SharedExoPlayerManager.releasePlayer(firstUrl, first)
            }
            val reopened = SharedExoPlayerManager.getPlayer(context, firstUrl)
            try {
                assertEquals(Player.REPEAT_MODE_OFF, reopened.repeatMode)
            } finally {
                SharedExoPlayerManager.releasePlayer(firstUrl, reopened)
            }
        }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    @Test
    fun inlinePlaybackSurvivesPhotosAcrossPostsUntilAnotherVideoIsSelected() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        SharkordClient.initialize(context)
        val video = FileInfo("speech", "speech.mp4", "speech.mp4")
        val slide = FileInfo("slide", "slide.png", "slide.png")
        val message = Message(1, "", 1, 1, 0L, files = listOf(video, slide))
        val selected = mutableStateOf<String?>(null)
        val viewerVideo = mutableStateOf<ViewerAttachment?>(null)
        rule.setContent {
            SharkordTheme {
                MessageItem(
                    message = message, previousMessage = null, users = emptyList(),
                    roles = emptyList(), ownUserId = 1,
                    fullscreenMediaId = selected.value?.takeIf { id -> message.files.any { it.id == id } },
                    viewerOpen = selected.value != null,
                    viewerVideo = viewerVideo.value
                )
            }
        }
        val url = requireNotNull(SharkordClient.getFileUrl(video))
        // Release each probe immediately so the test itself never keeps playback alive.
        fun checkInline(expected: Boolean) = rule.runOnIdle {
            val player = SharedExoPlayerManager.getPlayer(context, url)
            try {
                assertEquals(expected, player.playWhenReady)
            } finally {
                SharedExoPlayerManager.releasePlayer(url, player)
            }
        }
        rule.onNodeWithContentDescription("Play").performTouchInput { click() }
        checkInline(true)
        rule.runOnIdle { selected.value = slide.id }
        checkInline(true)
        rule.runOnIdle {
            selected.value = video.id
            viewerVideo.value = ViewerAttachment(message.id, video)
        }
        rule.runOnIdle { selected.value = slide.id }
        checkInline(true)
        rule.runOnIdle {
            selected.value = null
            viewerVideo.value = null
        }
        checkInline(true)
        rule.runOnIdle {
            selected.value = video.id
            viewerVideo.value = ViewerAttachment(message.id, video)
        }
        rule.runOnIdle {
            selected.value = "other-post"
            viewerVideo.value = null
        }
        checkInline(true)
        rule.runOnIdle {
            viewerVideo.value = ViewerAttachment(2, FileInfo("another", "other.mp4", "other.mp4"))
        }
        checkInline(false)
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    @Test
    fun playButtonStartsInlineWhileSurroundingThumbnailOpensViewerAndHandlesLongPress() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        SharkordClient.initialize(context)
        val video = FileInfo(id = "video", name = "clip.mp4", mimeType = "video/mp4")
        val message = Message(
            id = 1, content = "", channelId = 1, userId = 1, createdAt = 0L,
            files = listOf(video)
        )
        val opened = mutableListOf<FileInfo>()
        val longPressed = mutableListOf<FileInfo>()
        rule.setContent {
            SharkordTheme {
                MessageItem(
                    message = message,
                    previousMessage = null,
                    users = emptyList(),
                    roles = emptyList(),
                    ownUserId = 1,
                    onMediaClick = { opened.add(it) },
                    onMediaLongClick = { longPressed.add(it) }
                )
            }
        }

        val play = rule.onNodeWithContentDescription("Play")
        val thumbnail = play.onParent()
        thumbnail.performTouchInput { click(Offset(width * 0.12f, centerY)) }
        thumbnail.performTouchInput { longClick(Offset(width * 0.12f, centerY)) }
        rule.runOnIdle {
            assertEquals(listOf(video), opened)
            assertEquals(listOf(video), longPressed)
        }
        play.performTouchInput { click(center) }
        rule.runOnIdle {
            assertEquals(listOf(video), opened)
            val url = requireNotNull(SharkordClient.getFileUrl(video))
            // A new player would default to paused. The button must have started this one.
            val inline = SharedExoPlayerManager.getPlayer(context, url)
            try {
                assertTrue(inline.playWhenReady)
            } finally {
                SharedExoPlayerManager.releasePlayer(url, inline)
            }
        }
    }
}
