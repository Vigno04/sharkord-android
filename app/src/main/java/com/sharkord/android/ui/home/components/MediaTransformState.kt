package com.sharkord.android.ui.home.components

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs

internal enum class MediaFlick { Previous, Next, Close }

/**
 * Coordinates gestures and rendering for one attachment. Attach [gestures] to the stationary
 * container, [mediaLayer] to the media itself and [seekBar] to the video timeline.
 *
 * @param onAspectRatioChanged Reports a new width-to-height ratio when the media is measured.
 */
internal class MediaTransformState(private val onAspectRatioChanged: (Float) -> Unit = {}) {
    var transform by mutableStateOf(MediaTransform())
        private set
    var onFlick: ((MediaFlick) -> Unit)? = null
    var onPanelSwipe: ((Float) -> Unit)? = null
    private var startedOnSeekBar = false
    private var motionVersion = 0L

    // Hit testing belongs to the bar. Remember the original hit even after leaving it.
    val seekBar = Modifier.pointerInput(this) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            startedOnSeekBar = true
        }
    }

    private var size = IntSize.Zero
    private var aspect = 0f
    private var coveredLeft = 0
    private var fitWidth = 0
    private var viewport: MediaViewport? = null

    fun setAspectRatio(value: Float) {
        if (value > 0f && value.isFinite() && aspect != value) {
            aspect = value
            onAspectRatioChanged(value)
            updateViewport()
        }
    }

    fun setCoveredLeft(left: Int) {
        if (coveredLeft == left) return
        coveredLeft = left
        updateViewport()
    }

    /**
     * Recompute pan bounds on every layout change. A panel can leave just one pixel
     * visible, so keep the last fit width even if the media aspect ratio arrives late.
     *
     * @param refit Use the currently visible width and reset zoom and pan on double-tap.
     */
    private fun updateViewport(refit: Boolean = false) {
        if (size.width <= coveredLeft || size.height <= 0) {
            // Full panel coverage invalidates a flick even if the panel moves back before up.
            motionVersion++
            return
        }
        if (refit) fitWidth = size.width - coveredLeft
        val previous = viewport
        val width = size.width.toFloat()
        val height = size.height.toFloat()
        val ratio = if (aspect > 0f) aspect else width / height
        val bounds = MediaViewport(
            size.width, size.height,
            minOf(width, height * ratio), minOf(height, width / ratio),
            coveredLeft = coveredLeft.toFloat(),
            fitWidth = fitWidth.toFloat()
        )
        if (bounds == previous && !refit) return
        val wasFitted = previous == null || transform == previous.fit()
        motionVersion++
        viewport = bounds
        transform = if (refit || wasFitted) bounds.fit() else bounds.constrain(transform)
    }

    val mediaLayer = Modifier.graphicsLayer {
        val current = transform
        scaleX = current.scale
        scaleY = current.scale
        translationX = current.translationX
        translationY = current.translationY
    }

    private val viewportModifier = Modifier.clipToBounds().onSizeChanged {
        if (size == it) return@onSizeChanged
        size = it
        // A chat can be measured behind a fully open panel. Use its layout width
        // in that case, before the first sliver of the chat becomes visible.
        fitWidth = if (size.width > coveredLeft) size.width - coveredLeft else size.width
        updateViewport()
    }

    /**
     * Tracks gestures in viewer coordinates. A second finger takes over from a pending tap
     * or seek. Consume each pointer count change and rebase [MediaGestureReference] without
     * moving or scaling the media, since the centroid can jump even with stationary fingers.
     *
     * Only a single-finger gesture outside the seek bar can trigger [onFlick]. A pan, zoom
     * or viewport change cancels it. The side panel changes the viewer width or its left
     * overlap. Scrolling the message list behind the viewer affects neither.
     *
     * On release, measure net travel along the dominant axis (at least
     * 48 dp) and average speed from first down to last up. Image flicks and vertical video
     * flicks require 600 dp/s. Horizontal video flicks require 750 dp/s so slower swipes
     * that meet the distance threshold can move the panel via [onPanelSwipe].
     *
     * @param video Enables timeline handling and slow panel swipes. Video panning needs two
     *     fingers, and lifting one after a pinch keeps the remaining touch consumed.
     * @param onTap Handles a single tap outside child controls. A double tap restores the fit.
     */
    fun Modifier.gestures(
        video: Boolean,
        onTap: () -> Unit = {}
    ) = then(viewportModifier).pointerInput(this@MediaTransformState, video) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            startedOnSeekBar = false
            val version = motionVersion
            val minDistance = 48.dp.toPx()
            val center = Offset(size.width / 2f, size.height / 2f)
            val start = down.position - center
            var reference = MediaGestureReference(transform, start.x, start.y, 0f)
            var count = 1
            var captured = false
            var multiple = false
            var delegated = false
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val fingers = event.changes.filter { it.pressed }
                val change = event.changes.first()
                val delta = change.position - down.position
                val distance = maxOf(abs(delta.x), abs(delta.y))
                if (fingers.isNotEmpty()) {
                    val centroid = fingers.fold(Offset.Zero) { sum, finger -> sum + finger.position } / fingers.size.toFloat()
                    val focus = centroid - center
                    val span = fingers.sumOf { (it.position - centroid).getDistance().toDouble() }.toFloat() / fingers.size
                    if (count != fingers.size) {
                        multiple = true
                        count = fingers.size
                        reference = MediaGestureReference(transform, focus.x, focus.y, span)
                        captured = true
                    } else {
                        if (!captured && !delegated && distance > viewConfiguration.touchSlop) {
                            // A slow start can still become a flick. Keep the panel still until release.
                            captured = !video || (!startedOnSeekBar && onFlick != null)
                            delegated = !captured
                        }
                        val bounds = viewport
                        if (captured && (count > 1 || !video) && bounds != null) {
                            val next = reference.transform(focus.x, focus.y, span, bounds)
                            if (transform != next) motionVersion++
                            transform = next
                        }
                    }
                } else if (!multiple && !delegated && !startedOnSeekBar && version == motionVersion &&
                    distance >= minDistance && onFlick != null
                ) {
                    captured = true
                    val horizontal = abs(delta.x) > abs(delta.y)
                    // Only horizontal video gestures compete with the channel panel.
                    val minSpeed = if (video && horizontal) 750.dp else 600.dp
                    val elapsed = (change.uptimeMillis - down.uptimeMillis).coerceAtLeast(1L)
                    val fast = distance >= minSpeed.toPx() * elapsed / 1000f
                    when {
                        fast && !horizontal -> onFlick?.invoke(MediaFlick.Close)
                        fast -> onFlick?.invoke(if (delta.x < 0f) MediaFlick.Next else MediaFlick.Previous)
                        video && horizontal -> onPanelSwipe?.invoke(delta.x)
                    }
                }
                // Retain ownership through the last up, including after a video pinch.
                if (captured) event.changes.forEach { it.consume() }
            } while (fingers.isNotEmpty())
        }
    }.combinedClickable(
        interactionSource = null,
        indication = null,
        onClick = onTap,
        onDoubleClick = { updateViewport(refit = true) }
    )
}
