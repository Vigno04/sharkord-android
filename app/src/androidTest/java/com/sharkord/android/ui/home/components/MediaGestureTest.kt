package com.sharkord.android.ui.home.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MediaGestureTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun doubleTapFitsVideoWithoutTogglingControlsOrInterceptingButtons() {
        val state = MediaTransformState()
        var taps = 0
        var buttonTaps = 0
        rule.setContent {
            Box(with(state) { Modifier.fillMaxSize().testTag("video").gestures { taps++ } }) {
                Box(Modifier.align(Alignment.Center).fillMaxWidth().height(48.dp).clickable { buttonTaps++ })
            }
        }
        val video = rule.onNodeWithTag("video")
        video.performTouchInput {
            down(0, center - Offset(width * 0.1f, 0f))
            down(1, center + Offset(width * 0.1f, 0f))
            updatePointerTo(0, center - Offset(width * 0.3f, 0f))
            updatePointerTo(1, center + Offset(width * 0.1f, 0f))
            move()
            up(1)
            up(0)
            doubleClick(center)
        }
        rule.runOnIdle {
            assertEquals(2, buttonTaps)
            assertEquals(2f, state.transform.scale, 0.01f)
            assertTrue(state.transform.translationX < 0f)
        }
        video.performTouchInput { doubleClick(Offset(width * 0.8f, height * 0.25f)) }
        rule.runOnIdle {
            assertEquals(MediaTransform(), state.transform)
            assertEquals(0, taps)
        }
    }

    @Test
    fun slidingPanelPreservesFitAndVideoZoomEvenWhenOnlyOnePixelIsVisible() {
        val state = MediaTransformState()
        rule.setContent {
            Box(with(state) { Modifier.fillMaxSize().testTag("video").gestures() })
        }
        val video = rule.onNodeWithTag("video")
        val width = video.fetchSemanticsNode().size.width
        rule.runOnIdle {
            state.setAspectRatio(16f / 9f)
            state.setCoveredLeft(width / 2)
            assertEquals(1f, state.transform.scale, 0.001f)
            state.setCoveredLeft(0)
        }
        video.performTouchInput {
            down(0, center - Offset(40f, 0f))
            down(1, center + Offset(40f, 0f))
            updatePointerTo(0, center - Offset(80f, 0f))
            updatePointerTo(1, center + Offset(80f, 0f))
            move()
            up(1)
            up(0)
        }
        rule.runOnIdle {
            for (left in listOf(width / 2, width - 1, width, width - 1, width / 2, 0)) {
                state.setCoveredLeft(left)
                assertEquals(2f, state.transform.scale, 0.001f)
            }
        }
    }

    @Test
    fun imageMeasuredBehindPanelUsesLayoutWidthUntilExplicitlyRefitted() {
        val state = MediaTransformState()
        rule.setContent {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                SideEffect { state.setCoveredLeft(constraints.maxWidth) }
                Box(with(state) { Modifier.fillMaxSize().testTag("image").gestures() })
            }
        }
        val image = rule.onNodeWithTag("image")
        val size = image.fetchSemanticsNode().size
        val width = size.width
        rule.runOnIdle {
            state.setCoveredLeft(width - 1)
            // Use a width-limited image in either screen orientation.
            state.setAspectRatio(2f * width / size.height)
            state.setCoveredLeft(width / 2)
            assertEquals(1f, state.transform.scale, 0.001f)
        }
        image.performTouchInput { doubleClick(Offset(width * 0.75f, centerY)) }
        rule.runOnIdle {
            val fitted = (width - width / 2).toFloat() / width
            assertEquals(fitted, state.transform.scale, 0.001f)
            state.setCoveredLeft(0)
            assertEquals(fitted, state.transform.scale, 0.001f)
        }
    }

    @Test
    fun imageAcceptsSingleFingerPanOnlyWhileZoomed() {
        val state = MediaTransformState()
        rule.setContent {
            Box(with(state) { Modifier.fillMaxSize().testTag("image").gestures() }) {
                Box(Modifier.fillMaxSize().then(state.mediaLayer))
            }
        }
        val image = rule.onNodeWithTag("image")
        image.performTouchInput { swipeLeft() }
        rule.runOnIdle { assertEquals(MediaTransform(), state.transform) }
        image.performTouchInput {
            down(0, centerLeft + Offset(width * 0.4f, 0f))
            down(1, centerLeft + Offset(width * 0.6f, 0f))
            updatePointerTo(0, centerLeft + Offset(width * 0.3f, 0f))
            updatePointerTo(1, centerLeft + Offset(width * 0.7f, 0f))
            move()
            up(1)
            up(0)
        }
        image.performTouchInput { swipeLeft() }
        rule.runOnIdle {
            assertEquals(2f, state.transform.scale, 0.01f)
            assertTrue(state.transform.translationX < 0f)
        }
    }

    @Test
    fun zoomedVideoPansUntilTheEdgeAndNeedsANewGestureToFlick() {
        val state = MediaTransformState()
        val flicks = mutableListOf<MediaFlick>()
        state.onFlick = { flicks.add(it) }
        rule.setContent {
            Box(with(state) { Modifier.fillMaxSize().testTag("video").gestures() })
        }
        val video = rule.onNodeWithTag("video")
        val size = video.fetchSemanticsNode().size
        // The video still fits vertically at 2×, even on a landscape device.
        rule.runOnIdle { state.setAspectRatio(3f * size.width / size.height) }
        video.performTouchInput {
            down(0, center - Offset(40f, 0f))
            down(1, center + Offset(40f, 0f))
            updatePointerTo(0, center - Offset(80f, 0f))
            updatePointerTo(1, center + Offset(80f, 0f))
            move()
            up(1)
        }
        // Lifting a finger must not move the video. The next move pans from the new anchor.
        rule.runOnIdle { assertEquals(MediaTransform(2f), state.transform) }
        video.performTouchInput { moveTo(0, center + Offset(0f, 60f)) }
        rule.runOnIdle { assertEquals(MediaTransform(2f, 80f, 0f), state.transform) }
        video.performTouchInput {
            moveTo(0, center - Offset(80f, 0f))
            up(0)
        }
        rule.runOnIdle {
            assertEquals(MediaTransform(2f), state.transform)
            assertTrue(flicks.isEmpty())
        }

        // A new slow drag pans immediately.
        video.performTouchInput {
            down(center)
            moveTo(center + Offset(64.dp.toPx(), 0f), 400)
        }
        rule.runOnIdle { assertTrue(state.transform.translationX > 0f) }
        video.performTouchInput {
            up()
            swipeLeft(durationMillis = 100)
        }
        val edge = rule.runOnIdle {
            assertTrue(flicks.isEmpty())
            assertEquals(-size.width / 2f, state.transform.translationX, 0.01f)
            state.transform
        }

        // At the edge a slow outward drag does nothing. A fresh flick can browse or close.
        video.performTouchInput {
            swipeLeft(durationMillis = 100)
            swipe(center, center - Offset(64.dp.toPx(), 0f), 400)
            swipe(center, topCenter, 100)
        }
        rule.runOnIdle {
            assertEquals(edge, state.transform)
            assertEquals(listOf(MediaFlick.Next, MediaFlick.Close), flicks)
        }
    }

    @Test
    fun pinchCancelsTapAndKeepsSingleFingerControlsAvailableWhileZoomed() {
        val zoom = MediaTransformState()
        val playbackPosition = mutableIntStateOf(0)
        var taps = 0
        var seeks = 0
        var cancellations = 0
        rule.setContent {
            val position = playbackPosition.intValue
            Box(with(zoom) { Modifier.fillMaxSize().testTag("player").gestures() }) {
                Box(
                    Modifier.fillMaxSize().testTag("controls-$position")
                        .then(zoom.seekBar)
                        .clickable { taps++ }
                        .pointerInput(Unit) {
                            detectHorizontalDragGestures(
                                onDragEnd = { seeks++ },
                                onDragCancel = { cancellations++ }
                            ) { _, _ -> }
                        }
                )
            }
        }

        val player = rule.onNodeWithTag("player")
        player.performTouchInput {
            down(0, centerLeft + Offset(width * 0.4f, 0f))
            down(1, centerLeft + Offset(width * 0.6f, 0f))
            updatePointerTo(0, centerLeft + Offset(width * 0.3f, 0f))
            updatePointerTo(1, centerLeft + Offset(width * 0.7f, 0f))
            move()
            up(1)
            up(0)
        }
        rule.runOnIdle {
            assertEquals(2f, zoom.transform.scale, 0.01f)
            playbackPosition.intValue = 150
        }
        rule.runOnIdle {
            assertEquals("Playback updates must preserve zoom", 2f, zoom.transform.scale, 0.01f)
            assertEquals(0, taps)
            assertEquals(0, seeks)
        }
        player.performTouchInput {
            down(0, centerLeft + Offset(width * 0.2f, 0f))
            moveTo(0, center)
            down(1, center + Offset(80f, 0f))
            up(0)
            // The remaining finger pans even when the gesture began as a seek.
            moveTo(1, center)
            up(1)
        }
        rule.runOnIdle {
            assertEquals(-80f, zoom.transform.translationX, 0.01f)
            assertEquals(1, cancellations)
            assertEquals(0, seeks)
        }
        player.performTouchInput { click() }
        player.performTouchInput { swipeLeft() }
        rule.runOnIdle {
            assertEquals(1, taps)
            assertEquals(1, seeks)
            assertEquals(2f, zoom.transform.scale, 0.01f)
        }
    }

    @Test
    fun videoConsumesSlowSwipesAndRecognizesFlicksAfterASlowStart() {
        val state = MediaTransformState()
        val flicks = mutableListOf<MediaFlick>()
        var parentDrags = 0
        state.onFlick = { flicks.add(it) }
        rule.setContent {
            Box(Modifier.fillMaxSize().pointerInput(Unit) {
                detectHorizontalDragGestures { _, _ -> parentDrags++ }
            }) {
                Box(with(state) { Modifier.fillMaxSize().testTag("video").gestures() })
            }
        }
        val video = rule.onNodeWithTag("video")
        for (direction in listOf(-1f, 1f)) {
            video.performTouchInput {
                val start = center - Offset(direction * width * 0.4f, 0f)
                down(start)
                moveTo(start + Offset(direction * 24.dp.toPx(), 0f), 100)
                moveTo(center + Offset(direction * width * 0.4f, 0f), 40)
                up()
            }
        }
        video.performTouchInput {
            swipe(center, center + Offset(80.dp.toPx(), 0f), 400)
            swipe(center, center - Offset(80.dp.toPx(), 0f), 400)
        }
        rule.runOnIdle {
            assertEquals(listOf(MediaFlick.Next, MediaFlick.Previous), flicks)
            assertEquals(0, parentDrags)
        }
    }

    @Test
    fun flicksUseTheSameDistanceAndSpeedInBothAxes() {
        val state = MediaTransformState()
        val actions = mutableListOf<MediaFlick>()
        state.onFlick = { actions.add(it) }
        rule.setContent {
            Box(with(state) { Modifier.fillMaxSize().testTag("media").gestures() })
        }
        rule.onNodeWithTag("media").performTouchInput {
            // Below 48 dp, or below 600 dp/s.
            swipe(center, center + Offset(40.dp.toPx(), 0f), 50)
            swipe(center, center + Offset(55.dp.toPx(), 0f), 100)
            swipe(center, center - Offset(55.dp.toPx(), 0f), 100)
            swipe(center, center + Offset(0f, 55.dp.toPx()), 100)
            // 700 dp/s used to fall below the horizontal video threshold.
            swipe(center, center + Offset(70.dp.toPx(), 0f), 100)
            swipe(center, center - Offset(70.dp.toPx(), 0f), 100)
            swipe(center, center - Offset(0f, 70.dp.toPx()), 100)
            swipe(center, center + Offset(0f, 70.dp.toPx()), 100)
        }
        rule.runOnIdle {
            assertEquals(listOf(MediaFlick.Previous, MediaFlick.Next, MediaFlick.Close, MediaFlick.Close), actions)
        }
    }

    @Test
    fun videoKeepsDragsAwayFromTheChatEvenWithoutAFlickHandler() {
        val zoom = MediaTransformState()
        var swipes = 0
        rule.setContent {
            Box(Modifier.fillMaxSize().testTag("chat").pointerInput(Unit) {
                detectHorizontalDragGestures { _, _ -> swipes++ }
            }) {
                Box(with(zoom) { Modifier.fillMaxWidth().height(120.dp).testTag("video").gestures() })
            }
        }
        val video = rule.onNodeWithTag("video")
        video.performTouchInput {
            down(0, centerLeft + Offset(width * 0.2f, 0f))
            moveTo(0, center)
            down(1, centerLeft + Offset(width * 0.8f, 0f))
            up(1)
            moveTo(0, centerRight)
            up(0)
        }
        video.performTouchInput { swipe(center, centerRight, 600) }
        rule.runOnIdle { assertEquals(0, swipes) }
        rule.onNodeWithTag("chat").performTouchInput {
            swipe(Offset(centerX, height * 0.8f), Offset(width * 0.9f, height * 0.8f), 600)
        }
        rule.runOnIdle { assertTrue(swipes > 0) }
    }

    @Test
    fun pointerChangesRebaseWithoutMovingAndTheRemainingFingerCanPanAnImage() {
        val state = MediaTransformState()
        rule.setContent {
            Box(with(state) { Modifier.fillMaxSize().testTag("image").gestures() })
        }
        val image = rule.onNodeWithTag("image")
        image.performTouchInput {
            down(0, center)
            down(1, center + Offset(60f, 0f))
            updatePointerTo(0, center - Offset(30f, 0f))
            updatePointerTo(1, center + Offset(90f, 0f))
            move()
        }
        val expected = MediaTransform(2f, -30f, 0f)
        rule.runOnIdle { assertEquals(expected, state.transform) }
        image.performTouchInput { down(2, center + Offset(0f, 100f)) }
        rule.runOnIdle { assertEquals(expected, state.transform) }
        image.performTouchInput { up(1); up(2) }
        rule.runOnIdle { assertEquals(expected, state.transform) }
        image.performTouchInput { moveTo(0, center); up(0) }
        rule.runOnIdle { assertEquals(MediaTransform(2f), state.transform) }
    }

    @Test
    fun remainingFingerCannotFlickEvenWhenTheMediaStaysStill() {
        val state = MediaTransformState()
        val actions = mutableListOf<MediaFlick>()
        state.onFlick = { actions.add(it) }
        rule.setContent {
            Box(with(state) { Modifier.fillMaxSize().testTag("video").gestures() })
        }
        val video = rule.onNodeWithTag("video")
        video.performTouchInput {
            down(0, center)
            down(1, center + Offset(60f, 0f))
            up(1)
            moveTo(0, centerLeft, 40)
            up(0)
        }
        rule.runOnIdle {
            assertEquals(MediaTransform(), state.transform)
            assertTrue(actions.isEmpty())
        }
        video.performTouchInput { swipeLeft(durationMillis = 100) }
        rule.runOnIdle { assertEquals(listOf(MediaFlick.Next), actions) }
    }

    @Test
    fun flickRequiresStationaryContentThroughoutTheGesture() {
        val state = MediaTransformState()
        val actions = mutableListOf<MediaFlick>()
        state.onFlick = { actions.add(it) }
        rule.setContent {
            Box(with(state) { Modifier.fillMaxSize().testTag("image").gestures() })
        }
        val image = rule.onNodeWithTag("image")
        image.performTouchInput { down(center) }
        // Panel movement cancels the flick even when the final viewport matches the initial one.
        rule.runOnIdle {
            state.setCoveredLeft(100)
            state.setCoveredLeft(0)
        }
        image.performTouchInput { moveTo(centerLeft); up() }
        rule.runOnIdle { assertTrue(actions.isEmpty()) }

        image.performTouchInput {
            down(0, center - Offset(30f, 0f))
            down(1, center + Offset(30f, 0f))
            updatePointerTo(0, center - Offset(60f, 0f))
            updatePointerTo(1, center + Offset(60f, 0f))
            move()
            up(1)
            up(0)
            swipeLeft(durationMillis = 100)
        }
        val edge = rule.runOnIdle { state.transform }
        image.performTouchInput {
            down(center)
            moveTo(center + Offset(50f, 0f))
            moveTo(centerLeft)
            up()
        }
        rule.runOnIdle {
            assertEquals(edge, state.transform)
            assertTrue(actions.isEmpty())
        }
        image.performTouchInput { swipeLeft(durationMillis = 100) }
        rule.runOnIdle { assertEquals(listOf(MediaFlick.Next), actions) }
    }

    @Test
    fun seekBarOwnsFlickEvenIfItEndsOutsideTheBar() {
        val state = MediaTransformState()
        val actions = mutableListOf<MediaFlick>()
        state.onFlick = { actions.add(it) }
        rule.setContent {
            Box(with(state) { Modifier.fillMaxSize().testTag("video").gestures() }) {
                Box(Modifier.align(Alignment.Center).fillMaxWidth().height(22.dp).then(state.seekBar))
            }
        }
        val video = rule.onNodeWithTag("video")
        video.performTouchInput { swipe(center, topCenter, 100) }
        video.performTouchInput { swipeLeft(durationMillis = 100) }
        rule.runOnIdle { assertTrue(actions.isEmpty()) }
        video.performTouchInput { swipe(Offset(centerX, height * 0.8f), topCenter, 100) }
        rule.runOnIdle { assertEquals(listOf(MediaFlick.Close), actions) }

        video.performTouchInput {
            down(0, center - Offset(40f, 0f))
            down(1, center + Offset(40f, 0f))
            updatePointerTo(0, center - Offset(80f, 0f))
            updatePointerTo(1, center + Offset(80f, 0f))
            move()
            up(1)
            up(0)
            swipe(center, topLeft, 100)
        }
        rule.runOnIdle {
            assertEquals(MediaTransform(2f), state.transform)
            assertEquals(listOf(MediaFlick.Close), actions)
        }
    }
}
