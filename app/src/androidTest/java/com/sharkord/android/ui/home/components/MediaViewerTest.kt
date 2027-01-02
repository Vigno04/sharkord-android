package com.sharkord.android.ui.home.components

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.graphics.createBitmap
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.sharkord.android.R
import com.sharkord.android.data.model.FileInfo
import com.sharkord.android.data.model.Message
import com.sharkord.android.data.network.SharkordClient
import com.sharkord.android.ui.components.ImageCacheManager
import com.sharkord.android.ui.home.ChannelCacheEntry
import com.sharkord.android.ui.home.MessagesCacheManager
import com.sharkord.android.ui.home.components.chat.MediaLightboxViewer
import com.sharkord.android.ui.theme.SharkordTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalLayoutApi::class)
class MediaViewerTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val previousServer = SharkordClient.currentServerUrl
    private val server = "https://viewer-test.invalid"
    private val image = FileInfo("1", "test.png", "first.png")
    private val close get() = rule.onNodeWithContentDescription("Close")

    @Before
    fun cacheImage() {
        rule.runOnUiThread {
            SharkordClient.initialize(rule.activity)
            SharkordClient.currentServerUrl = server
        }
        cacheBitmap(image, 320, 180)
    }

    private fun cacheBitmap(file: FileInfo, width: Int, height: Int, fullColor: Int = android.graphics.Color.BLUE) {
        val bitmap = createBitmap(width, height)
        bitmap.eraseColor(android.graphics.Color.BLUE)
        val url = requireNotNull(SharkordClient.getFileUrl(file))
        for (key in listOf(url, "full_$url")) {
            if (key != url) bitmap.eraseColor(fullColor)
            ImageCacheManager.getDiskCacheFile(key).outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        bitmap.recycle()
    }

    @After
    fun restoreServer() {
        SharkordClient.currentServerUrl = previousServer
    }

    private fun waitForImage(name: String) {
        rule.waitUntil(10000) {
            rule.onAllNodesWithContentDescription(name).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForNavigation(visible: Boolean) {
        rule.waitUntil(5000) {
            rule.runOnUiThread {
                ViewCompat.getRootWindowInsets(rule.activity.window.decorView)
                    ?.isVisible(WindowInsetsCompat.Type.navigationBars()) == visible
            }
        }
    }

    @Test
    fun inactiveChatRestoresNavigationAndReturningRespectsHiddenControls() {
        val active = mutableStateOf(true)
        val channel = -91
        val post = Message(1, "Post", channel, 1, 0L, files = listOf(image))
        MessagesCacheManager.updateChannelCache(channel, ChannelCacheEntry(listOf(post), null, true))
        rule.runOnUiThread { rule.activity.enableEdgeToEdge() }
        rule.setContent {
            SharkordTheme {
                ChatPanel(
                    channelId = channel, channelName = "Test", users = emptyList(),
                    roles = emptyList(), customEmojis = emptyList(), onBackClick = {},
                    isActive = active.value, isTablet = true, isChatFullScreen = false
                )
            }
        }
        waitForImage(image.displayName)
        rule.onNodeWithContentDescription(image.displayName).performTouchInput { click() }
        close.assertExists()
        rule.onRoot().performTouchInput { click() }
        waitForNavigation(false)
        rule.runOnIdle { active.value = false }
        waitForNavigation(true)
        rule.runOnIdle { active.value = true }
        waitForNavigation(false)
        close.assertDoesNotExist()
    }

    @Test
    fun panelSwipesIgnoreViewerHeaderAndResumeAfterDismissal() {
        val channel = -96
        val post = Message(1, "Post", channel, 1, 0L, files = listOf(image))
        MessagesCacheManager.updateChannelCache(channel, ChannelCacheEntry(listOf(post), null, true))
        var panelDrags = 0
        rule.setContent {
            SharkordTheme {
                ChatPanel(
                    channelId = channel, channelName = "Test", users = emptyList(),
                    roles = emptyList(), customEmojis = emptyList(), onBackClick = {},
                    panelSwipeModifier = Modifier.pointerInput(Unit) {
                        detectHorizontalDragGestures(onDragStart = { panelDrags++ }) { change, _ ->
                            change.consume()
                        }
                    }
                )
            }
        }
        waitForImage(image.displayName)
        rule.onNodeWithContentDescription(image.displayName).performTouchInput { click() }
        // The close button sits outside the media's pan and flick detector.
        val start = close.fetchSemanticsNode().boundsInRoot.center
        rule.onRoot().performTouchInput { swipe(start, start + Offset(130.dp.toPx(), 0f), 420) }
        close.assertIsDisplayed()
        rule.runOnIdle { assertEquals(0, panelDrags) }

        close.performTouchInput { click() }
        close.assertDoesNotExist()
        rule.onRoot().performTouchInput { swipeRight(durationMillis = 420) }
        rule.runOnIdle { assertEquals(1, panelDrags) }
    }

    @Test
    fun hiddenControlsSurviveBrowsingUntilTheViewerCloses() {
        val channel = -95
        val previous = image.copy(id = "previous", originalName = "previous.png")
        val video = FileInfo("clip", "clip.mp4", "clip.mp4")
        val messages = (1..30).map { id ->
            val files = when (id) {
                1 -> listOf(video, previous)
                30 -> listOf(image)
                else -> emptyList()
            }
            Message(id, "Post $id", channel, 1, 0L, files = files)
        }
        MessagesCacheManager.updateChannelCache(channel, ChannelCacheEntry(messages, null, true))
        rule.runOnUiThread { rule.activity.enableEdgeToEdge() }
        rule.setContent {
            SharkordTheme {
                ChatPanel(
                    channelId = channel, channelName = "Test", users = emptyList(),
                    roles = emptyList(), customEmojis = emptyList(), onBackClick = {}
                )
            }
        }
        waitForImage(image.displayName)
        val thumbnail = rule.onNodeWithContentDescription(image.displayName)
        val screen = rule.onRoot()
        thumbnail.performTouchInput { click() }
        close.assertExists()
        screen.performTouchInput { click() }
        waitForNavigation(false)

        // The earlier post is offscreen, so only the viewer can show this image.
        screen.performTouchInput { swipeRight(durationMillis = 100) }
        waitForImage(previous.displayName)
        close.assertDoesNotExist()
        waitForNavigation(false)

        // Video loading and retry feedback must leave the viewer controls hidden.
        screen.performTouchInput { swipeRight(durationMillis = 100) }
        rule.onNodeWithContentDescription(previous.displayName).assertDoesNotExist()
        close.assertDoesNotExist()
        waitForNavigation(false)
        screen.performTouchInput { swipeLeft(durationMillis = 100) }
        waitForImage(previous.displayName)
        close.assertDoesNotExist()
        waitForNavigation(false)

        screen.performTouchInput { swipeLeft(durationMillis = 100) }
        rule.onAllNodesWithContentDescription(image.displayName).assertCountEquals(2)
        close.assertDoesNotExist()
        waitForNavigation(false)

        screen.performTouchInput { swipe(center, topCenter, 100) }
        waitForNavigation(true)
        thumbnail.performTouchInput { click() }
        rule.onNodeWithText(image.displayName).assertExists()
        close.assertExists()
    }

    /**
     * Flicks from a fullscreen photo to a player with no network or decoder activity.
     *
     * @param autoPlay Whether to request playback when acquiring the player.
     * @param waitForSurface Hold autoplay until the test supplies a video aspect ratio.
     */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun flickToSharedVideo(autoPlay: Boolean, waitForSurface: Boolean = false) {
        val video = FileInfo("clip", "clip.mp4", "clip.mp4")
        val current = mutableStateOf(image)
        rule.runOnUiThread { rule.activity.enableEdgeToEdge() }
        rule.setContent {
            SharkordTheme {
                MediaLightboxViewer(
                    file = current.value,
                    onClose = {},
                    onDownload = {},
                    onShare = {},
                    onBrowse = { current.value = video }
                )
            }
        }
        waitForImage(image.displayName)
        rule.onRoot().performTouchInput { click() }
        waitForNavigation(false)

        val url = requireNotNull(SharkordClient.getFileUrl(video))
        val player = rule.runOnUiThread {
            SharedExoPlayerManager.getPlayer(rule.activity, url, autoPlay, waitForSurface).apply { stop() }
        }
        try {
            rule.onRoot().performTouchInput { swipeLeft(durationMillis = 100) }
            rule.onNodeWithContentDescription(image.displayName).assertDoesNotExist()
            rule.runOnIdle { assertEquals(autoPlay && !waitForSurface, player.playWhenReady) }
        } finally {
            rule.runOnUiThread { SharedExoPlayerManager.releasePlayer(url, player) }
        }
    }

    /**
     * Supplies the ratio as PlayerView would on receipt of the decoded video size.
     *
     * @param expectAutoPlay Expected playWhenReady after the surface becomes visible.
     */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun fitVideoSurface(expectAutoPlay: Boolean) {
        val view = rule.runOnIdle {
            val view = rule.activity.findViewById<PlayerView>(R.id.player_view)
            assertEquals(0f, view.videoSurfaceView!!.alpha)
            view.findViewById<AspectRatioFrameLayout>(androidx.media3.ui.R.id.exo_content_frame)
                .setAspectRatio(16f / 9)
            view
        }
        rule.waitUntil(5000) { rule.runOnUiThread { view.videoSurfaceView!!.alpha == 1f } }
        rule.runOnIdle {
            val surface = view.videoSurfaceView!!
            assertEquals(16f / 9, surface.width.toFloat() / surface.height, 0.02f)
            assertEquals(expectAutoPlay, view.player!!.playWhenReady)
        }
    }

    @Test
    fun autoplayWaitsForFittedVideoWithoutRevealingControls() {
        flickToSharedVideo(autoPlay = true, waitForSurface = true)
        close.assertDoesNotExist()
        waitForNavigation(false)
        fitVideoSurface(expectAutoPlay = true)
        close.assertDoesNotExist()
        waitForNavigation(false)
    }

    @Test
    fun backgroundPauseCancelsAutoplayBeforeTheVideoFits() {
        flickToSharedVideo(autoPlay = true, waitForSurface = true)
        close.assertDoesNotExist()
        rule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        close.assertExists()
        fitVideoSurface(expectAutoPlay = false)
        rule.onNodeWithContentDescription("Play").assertIsDisplayed()
        waitForNavigation(true)
    }

    @Test
    fun flickToPausedVideoRevealsControlsAndKeepsThemVisibleOnTap() {
        flickToSharedVideo(autoPlay = false)
        close.assertExists()
        fitVideoSurface(expectAutoPlay = false)
        rule.onNodeWithContentDescription("Play").assertIsDisplayed()
        waitForNavigation(true)
        rule.onRoot().performTouchInput { click(Offset(width * 0.2f, centerY)) }
        // Let both the double-tap window and the playback auto-hide delay elapse.
        rule.mainClock.advanceTimeBy(3_000)
        close.assertExists()
        rule.onNodeWithContentDescription("Play").assertIsDisplayed()
        waitForNavigation(true)
    }

    @Test
    fun backgroundPauseRevealsControlsOnPreviouslyHiddenVideo() {
        flickToSharedVideo(autoPlay = true)
        close.assertDoesNotExist()
        rule.onNodeWithContentDescription("Play").assertDoesNotExist()
        waitForNavigation(false)
        rule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        close.assertExists()
        rule.onNodeWithContentDescription("Play").assertIsDisplayed()
        waitForNavigation(true)
    }

    @Test
    fun portraitFitsOnOpenAndAfterBrowsingWithSlightlyDiagonalFlicks() {
        val portrait = FileInfo("portrait", "portrait.png", "portrait.png")
        cacheBitmap(portrait, 120, 480)
        val current = mutableStateOf(portrait)
        rule.setContent {
            SharkordTheme {
                MediaLightboxViewer(
                    file = current.value,
                    onClose = {},
                    onDownload = {},
                    onShare = {},
                    modifier = Modifier.testTag("viewer"),
                    onBrowse = { next -> current.value = if (next) image else portrait }
                )
            }
        }
        val viewer = rule.onNodeWithTag("viewer")
        repeat(2) {
            waitForImage(portrait.displayName)
            // The header overlays the top of the image, so a tall image reaches the bottom edge.
            val pixels = viewer.captureToImage().toPixelMap()
            val row = (0 until pixels.width).count { pixels[it, pixels.height / 2].blue > 0.5f }
            assertEquals(minOf(pixels.width.toFloat(), pixels.height / 4f), row.toFloat(), 2f)
            viewer.performTouchInput {
                swipe(Offset(width * 0.85f, centerY), Offset(width * 0.15f, centerY + 12.dp.toPx()), 100)
            }
            rule.onNodeWithText(image.displayName).assertExists()
            waitForImage(image.displayName)
            viewer.performTouchInput { swipeRight(durationMillis = 100) }
            rule.onNodeWithText(portrait.displayName).assertExists()
        }
    }

    @Test
    fun togglingControlsPreservesViewerAndFlicksLeaveTheHeaderAlone() {
        var exits = 0
        val browse = mutableListOf<Boolean>()
        rule.runOnUiThread { rule.activity.enableEdgeToEdge() }
        rule.setContent {
            SharkordTheme {
                Scaffold(contentWindowInsets = WindowInsets.systemBarsIgnoringVisibility) { padding ->
                    Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                        MediaLightboxViewer(
                            file = image,
                            onClose = { exits++ },
                            onDownload = {},
                            onShare = {},
                            modifier = Modifier.testTag("viewer"),
                            onBrowse = { browse.add(it) }
                        )
                    }
                }
            }
        }
        waitForImage(image.displayName)
        val viewer = rule.onNodeWithTag("viewer")
        val bounds = viewer.fetchSemanticsNode().boundsInRoot
        viewer.performTouchInput { click() }
        waitForNavigation(false)
        close.assertDoesNotExist()
        assertEquals(bounds, viewer.fetchSemanticsNode().boundsInRoot)
        viewer.performTouchInput { click() }
        waitForNavigation(true)
        close.assertExists()
        assertEquals(bounds, viewer.fetchSemanticsNode().boundsInRoot)
        viewer.performTouchInput { swipeLeft(durationMillis = 110) }
        viewer.performTouchInput { swipeRight(durationMillis = 110) }
        viewer.performTouchInput { swipe(center, Offset(centerX, height * 0.2f), 110) }
        viewer.performTouchInput { swipe(center, Offset(centerX, height * 0.8f), 110) }
        close.assertExists()
        rule.runOnIdle {
            assertEquals(listOf(true, false), browse)
            assertEquals(2, exits)
        }
    }

    @Test
    fun openingExpandsTheThumbnailAndCanReverseBeforeItFinishes() {
        val photo = FileInfo("transition", "transition.png", "transition.png")
        cacheBitmap(photo, 320, 180, fullColor = android.graphics.Color.RED)
        val channel = -92
        val post = Message(1, "Post", channel, 1, 0L, files = listOf(photo))
        MessagesCacheManager.updateChannelCache(channel, ChannelCacheEntry(listOf(post), null, true))
        rule.setContent {
            SharkordTheme {
                ChatPanel(
                    channelId = channel, channelName = "Test", users = emptyList(),
                    roles = emptyList(), customEmojis = emptyList(), onBackClick = {}
                )
            }
        }
        waitForImage(photo.displayName)
        val thumbnail = rule.onNodeWithContentDescription(photo.displayName)
        val start = thumbnail.fetchSemanticsNode().boundsInRoot
        val root = rule.onRoot()
        // Only the thumbnail is blue. The full-resolution image is red.
        fun thumbnailWidth(): Int {
            val pixels = root.captureToImage().toPixelMap()
            return (0 until pixels.height step 16).maxOf { y ->
                (0 until pixels.width step 4).count { x ->
                    val color = pixels[x, y]
                    color.blue > 0.9f && color.red < 0.1f
                } * 4
            }
        }
        rule.mainClock.autoAdvance = false
        thumbnail.performTouchInput { click() }
        rule.mainClock.advanceTimeBy(80)
        val early = thumbnailWidth()
        rule.mainClock.advanceTimeBy(64)
        val late = thumbnailWidth()
        check(early > start.width && late > early) { "Thumbnail widths: ${start.width}, $early, $late" }
        close.performTouchInput { click() }
        rule.mainClock.advanceTimeBy(112)
        check(thumbnailWidth() < late)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        close.assertDoesNotExist()
        thumbnail.assertIsDisplayed()

        thumbnail.performTouchInput { click() }
        rule.waitForIdle()
        close.assertIsDisplayed()
        rule.waitUntil(5000) { thumbnailWidth() == 0 }
        rule.mainClock.autoAdvance = false
        close.performTouchInput { click() }
        rule.mainClock.advanceTimeBy(144)
        check(thumbnailWidth() > start.width)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        thumbnail.assertIsDisplayed()
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    @Test
    fun offscreenVideoKeepsItsPlayerOnlyAcrossImagesInItsOwnPost() {
        val channel = -93
        val video = FileInfo("speech", "speech.mp4", "speech.mp4")
        val last = image.copy(id = "last", originalName = "last.png")
        val messages = (1..40).map { id ->
            val files = when (id) {
                1 -> listOf(video, image)
                40 -> listOf(last)
                else -> emptyList()
            }
            Message(id, "Post $id", channel, 1, 0L, files = files)
        }
        MessagesCacheManager.updateChannelCache(channel, ChannelCacheEntry(messages, null, true))
        rule.setContent {
            SharkordTheme {
                ChatPanel(
                    channelId = channel, channelName = "Test", users = emptyList(),
                    roles = emptyList(), customEmojis = emptyList(), onBackClick = {}
                )
            }
        }
        val url = requireNotNull(SharkordClient.getFileUrl(video))
        fun inspectPlayer(check: (Player) -> Unit) = rule.runOnIdle {
            val player = SharedExoPlayerManager.getPlayer(rule.activity, url)
            try {
                check(player)
            } finally {
                SharedExoPlayerManager.releasePlayer(url, player)
            }
        }
        waitForImage(last.displayName)
        rule.onNodeWithContentDescription(last.displayName).performTouchInput { click() }
        val screen = rule.onRoot()
        screen.performTouchInput { swipeRight(durationMillis = 100) }
        screen.performTouchInput { swipeRight(durationMillis = 100) }
        rule.onNodeWithText(video.displayName).assertExists()
        inspectPlayer {
            it.pause()
            it.repeatMode = Player.REPEAT_MODE_ONE
        }
        screen.performTouchInput { swipeLeft(durationMillis = 100) }
        rule.onNodeWithText(image.displayName).assertExists()
        inspectPlayer {
            assertEquals(false, it.playWhenReady)
            assertEquals(Player.REPEAT_MODE_ONE, it.repeatMode)
        }
        screen.performTouchInput { swipeLeft(durationMillis = 100) }
        rule.onNodeWithText(last.displayName).assertExists()
        inspectPlayer { assertEquals(Player.REPEAT_MODE_OFF, it.repeatMode) }
    }

    @Test
    fun scrollingMessagesBehindTheViewerDoesNotCancelAFlick() {
        val channel = -94
        val last = image.copy(id = "last", originalName = "last.png")
        val messages = (1..40).map { id ->
            val files = if (id == 40) listOf(image, last) else emptyList()
            Message(id, "Post $id", channel, 1, 0L, files = files)
        }
        MessagesCacheManager.updateChannelCache(channel, ChannelCacheEntry(messages, null, true))
        rule.setContent {
            SharkordTheme {
                ChatPanel(
                    channelId = channel, channelName = "Test", users = emptyList(),
                    roles = emptyList(), customEmojis = emptyList(), onBackClick = {}
                )
            }
        }
        waitForImage(last.displayName)
        rule.onNodeWithContentDescription(last.displayName).performTouchInput { click() }
        rule.onNodeWithText(last.displayName).assertExists()
        val messagesList = rule.onNode(hasScrollToIndexAction())
        fun scrollPosition() = messagesList.fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange].value()
        val before = scrollPosition()
        val screen = rule.onRoot()
        screen.performTouchInput { down(center) }
        // Simulate an independent scroll, such as following a new message.
        messagesList.performScrollToIndex(8)
        rule.waitForIdle()
        check(scrollPosition() != before)
        screen.performTouchInput {
            moveTo(centerRight, delayMillis = 80)
            up()
        }
        rule.onNodeWithText(image.displayName).assertExists()
    }

    @Test
    fun closeRevealsTheSelectedAttachmentInATallOffscreenPostBeforeDismissing() {
        val target = image.copy(id = "2", originalName = "second.png")
        val last = image.copy(id = "3", originalName = "last.png")
        val channel = -90
        val messages = (1..25).map { id ->
            Message(
                id = id,
                content = if (id == 1) "<p>" + "message ".repeat(600) + "</p>" else "Post $id",
                channelId = channel,
                userId = 1,
                createdAt = 0L,
                files = when (id) {
                    1 -> listOf(image, target)
                    25 -> listOf(last)
                    else -> emptyList()
                }
            )
        }
        MessagesCacheManager.updateChannelCache(channel, ChannelCacheEntry(messages, null, true))
        rule.setContent {
            SharkordTheme {
                ChatPanel(
                    channelId = channel,
                    channelName = "Test",
                    users = emptyList(),
                    roles = emptyList(),
                    customEmojis = emptyList(),
                    onBackClick = {}
                )
            }
        }
        waitForImage(last.displayName)
        rule.onNodeWithContentDescription(last.displayName).performTouchInput { click() }
        rule.onNodeWithText(last.displayName).assertExists()
        val screen = rule.onRoot()
        screen.performTouchInput { swipeRight(durationMillis = 100) }
        rule.onNodeWithText(target.displayName).assertExists()
        screen.performTouchInput { swipeRight(durationMillis = 100) }
        rule.onNodeWithText(image.displayName).assertExists()
        screen.performTouchInput { swipeLeft(durationMillis = 100) }
        rule.onNodeWithText(target.displayName).assertExists()

        // During the transition both the viewer and the selected thumbnail are present.
        rule.mainClock.autoAdvance = false
        screen.performTouchInput { swipe(center, Offset(centerX, height * 0.2f), 100) }
        rule.mainClock.advanceTimeBy(144)
        rule.onNodeWithText(target.displayName).assertExists()
        rule.onAllNodesWithContentDescription(target.displayName).assertCountEquals(2)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNodeWithText(target.displayName).assertDoesNotExist()
        val thumb = rule.onNodeWithContentDescription(target.displayName)
        thumb.assertIsDisplayed()
        val height = thumb.fetchSemanticsNode().boundsInRoot.height / rule.density.density
        check(height >= 159) { "Visible thumbnail height = $height dp" }
        thumb.performTouchInput { click() }
        close.performTouchInput { click() }
        rule.waitForIdle()
        rule.onNodeWithText(target.displayName).assertDoesNotExist()
        thumb.assertIsDisplayed()
    }

    @Test
    fun zoomedOutImageCentersInUncoveredAreaAndStaysPutWhenHeaderHides() {
        val panel = mutableFloatStateOf(0f)
        rule.setContent {
            SharkordTheme {
                BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBarsIgnoringVisibility)) {
                    val left = (constraints.maxWidth * panel.floatValue).toInt()
                    MediaLightboxViewer(
                        file = image,
                        onClose = {},
                        onDownload = {},
                        onShare = {},
                        modifier = Modifier.testTag("viewer"),
                        coveredLeft = left
                    )
                    Box(Modifier.fillMaxHeight().fillMaxWidth(panel.floatValue).background(Color.Black))
                }
            }
        }
        waitForImage(image.displayName)
        val viewer = rule.onNodeWithTag("viewer")
        viewer.performTouchInput {
            down(0, centerLeft + Offset(width * 0.1f, 0f))
            down(1, centerLeft + Offset(width * 0.9f, 0f))
            updatePointerTo(0, centerLeft + Offset(width * 0.42f, 0f))
            updatePointerTo(1, centerLeft + Offset(width * 0.58f, 0f))
            move()
            up(0)
            up(1)
        }
        /**
         * Checks the image center in the visible portion of the viewer.
         *
         * @param fraction Fraction of the viewer width covered by the left panel.
         * @param fitted Also verify the expected width after fitting the full image.
         */
        fun checkCenter(fraction: Float, fitted: Boolean = false) {
            val pixels = viewer.captureToImage().toPixelMap()
            val x = (pixels.width * (1f + fraction) / 2f).toInt()
            val y = pixels.height / 2
            val row = (0 until pixels.width).filter { pixels[it, y].blue - pixels[it, y].red > 0.5f }
            val column = (0 until pixels.height).filter { pixels[x, it].blue - pixels[x, it].red > 0.5f }
            assertEquals(x.toFloat(), (row.first() + row.last()) / 2f, 2f)
            assertEquals(y.toFloat(), (column.first() + column.last()) / 2f, 2f)
            if (fitted) {
                val availableWidth = pixels.width * (1f - fraction)
                val expectedWidth = minOf(availableWidth, pixels.height * 320f / 180f)
                assertEquals(expectedWidth, row.size.toFloat(), 2f)
            }
        }
        close.assertExists()
        checkCenter(0f)
        rule.runOnIdle { panel.floatValue = 0.4f }
        checkCenter(0.4f)
        viewer.performTouchInput { click(Offset(width * 0.7f, centerY)) }
        waitForNavigation(false)
        close.assertDoesNotExist()
        checkCenter(0.4f)
        viewer.performTouchInput { doubleClick(Offset(width * 0.8f, centerY)) }
        close.assertDoesNotExist()
        checkCenter(0.4f, fitted = true)
    }
}
