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
            Box(with(state) { Modifier.fillMaxSize().testTag("video").gestures(video = true) { taps++ } }) {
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
            Box(with(state) { Modifier.fillMaxSize().testTag("video").gestures(video = true) })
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
                Box(with(state) { Modifier.fillMaxSize().testTag("image").gestures(video = false) })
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
            Box(with(state) { Modifier.fillMaxSize().testTag("image").gestures(video = false) }) {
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
    fun pinchCancelsTapAndKeepsSingleFingerControlsAvailableWhileZoomed() {
        val zoom = MediaTransformState()
        val playbackPosition = mutableIntStateOf(0)
        var taps = 0
        var seeks = 0
        var cancellations = 0
        rule.setContent {
            val position = playbackPosition.intValue
            Box(with(zoom) { Modifier.fillMaxSize().testTag("player").gestures(video = true) }) {
                Box(Modifier.fillMaxSize().testTag("controls-$position").clickable { taps++ }.pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragEnd = { seeks++ },
                        onDragCancel = { cancellations++ }
                    ) { _, _ -> }
                })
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
            down(1, centerLeft + Offset(width * 0.8f, 0f))
            up(0)
            up(1)
        }
        rule.runOnIdle {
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
    fun videoFlicksNeverMoveThePanelEvenAfterASlowStart() {
        val state = MediaTransformState()
        val flicks = mutableListOf<MediaFlick>()
        val panelSwipes = mutableListOf<Float>()
        var parentDrags = 0
        state.onFlick = { flicks.add(it) }
        state.onPanelSwipe = { panelSwipes.add(it) }
        rule.setContent {
            Box(Modifier.fillMaxSize().pointerInput(Unit) {
                detectHorizontalDragGestures { _, _ -> parentDrags++ }
            }) {
                Box(with(state) { Modifier.fillMaxSize().testTag("video").gestures(video = true) })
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
        rule.runOnIdle {
            assertEquals(listOf(MediaFlick.Next, MediaFlick.Previous), flicks)
            assertTrue(panelSwipes.isEmpty())
            assertEquals(0, parentDrags)
        }
        video.performTouchInput {
            down(center)
            moveTo(center + Offset(80.dp.toPx(), 0f), 400)
        }
        rule.runOnIdle { assertTrue(panelSwipes.isEmpty()) }
        video.performTouchInput { up() }
        rule.runOnIdle {
            assertTrue(panelSwipes.single() > 0f)
            assertEquals(2, flicks.size)
            assertEquals(0, parentDrags)
        }
    }

    @Test
    fun onlyHorizontalVideoSwipesUseTheHigherFlickThreshold() {
        val state = MediaTransformState()
        val actions = mutableListOf<MediaFlick>()
        val panel = mutableListOf<Float>()
        state.onFlick = { actions.add(it) }
        state.onPanelSwipe = { panel.add(it) }
        rule.setContent {
            Box(with(state) { Modifier.fillMaxSize().testTag("video").gestures(video = true) })
        }
        rule.onNodeWithTag("video").performTouchInput {
            // Cover 70 dp in 100 ms in each direction, then go faster horizontally.
            swipe(center, center + Offset(70.dp.toPx(), 0f), 100)
            swipe(center, center - Offset(70.dp.toPx(), 0f), 100)
            swipe(center, center - Offset(0f, 70.dp.toPx()), 100)
            swipe(center, center - Offset(85.dp.toPx(), 0f), 100)
        }
        rule.runOnIdle {
            assertEquals(2, panel.size)
            assertTrue(panel[0] > 0f && panel[1] < 0f)
            assertEquals(listOf(MediaFlick.Close, MediaFlick.Next), actions)
        }
    }

    @Test
    fun panelSwipeCancelsOnSecondFingerAndResumesOnlyOnNewGesture() {
        val zoom = MediaTransformState()
        var swipes = 0
        var cancellations = 0
        rule.setContent {
            Box(Modifier.fillMaxSize().pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = { swipes++ },
                    onDragCancel = { cancellations++ }
                ) { _, _ -> }
            }) {
                Box(with(zoom) { Modifier.fillMaxSize().testTag("video").gestures(video = true) })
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
        rule.runOnIdle {
            assertEquals(1, cancellations)
            assertEquals(0, swipes)
        }
        video.performTouchInput { swipeLeft() }
        rule.runOnIdle { assertEquals(1, swipes) }
    }

    @Test
    fun pointerChangesRebaseWithoutMovingAndTheRemainingFingerCanPanAnImage() {
        val state = MediaTransformState()
        rule.setContent {
            Box(with(state) { Modifier.fillMaxSize().testTag("image").gestures(video = false) })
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
    fun flickRequiresStationaryContentThroughoutTheGesture() {
        val state = MediaTransformState()
        val actions = mutableListOf<MediaFlick>()
        state.onFlick = { actions.add(it) }
        rule.setContent {
            Box(with(state) { Modifier.fillMaxSize().testTag("image").gestures(video = false) })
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
            Box(with(state) { Modifier.fillMaxSize().testTag("video").gestures(video = true) }) {
                Box(Modifier.align(Alignment.Center).fillMaxWidth().height(22.dp).then(state.seekBar))
            }
        }
        val video = rule.onNodeWithTag("video")
        video.performTouchInput { swipe(center, topCenter, 100) }
        video.performTouchInput { swipeLeft(durationMillis = 100) }
        rule.runOnIdle { assertTrue(actions.isEmpty()) }
        video.performTouchInput { swipe(Offset(centerX, height * 0.8f), topCenter, 100) }
        rule.runOnIdle { assertEquals(listOf(MediaFlick.Close), actions) }
    }
}
