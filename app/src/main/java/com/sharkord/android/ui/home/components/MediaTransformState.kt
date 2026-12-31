package com.sharkord.android.ui.home.components

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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

    private val viewportModifier = Modifier.onSizeChanged {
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
     * After a pinch, the remaining finger can pan from its new position. The gesture stays
     * captured until the last finger lifts, so it cannot resume a seek or trigger a flick.
     *
     * A one-finger drag outside the seek bar pans along axes where the media overflows.
     * Only a single-finger gesture that leaves the media and viewport stationary can trigger
     * [onFlick]. Moving a panel can change the viewport width or overlap. Scrolling the
     * message list behind the viewer affects neither.
     *
     * Photos and videos both require at least 48 dp of net travel along the dominant axis
     * and an average speed of at least 600 dp/s from first down to last up. Once this detector
     * captures a drag, it consumes it through release even if it is too slow to trigger a flick.
     *
     * [ChatPanel] disables its own panel swipe detector while the viewer is open. This also
     * covers drags that start on a header button or on a seek bar that disappears mid-gesture.
     *
     * @param onTap Handles a single tap outside child controls. A double tap restores the fit.
     */
    fun Modifier.gestures(onTap: () -> Unit = {}) = then(viewportModifier).pointerInput(this@MediaTransformState) {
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
                        if (!captured && !startedOnSeekBar && distance > viewConfiguration.touchSlop) {
                            captured = true
                        }
                        val bounds = viewport
                        if (captured && bounds != null) {
                            val next = reference.transform(focus.x, focus.y, span, bounds)
                            if (transform != next) motionVersion++
                            transform = next
                        }
                    }
                } else if (!multiple && !startedOnSeekBar &&
                    version == motionVersion && distance >= minDistance
                ) {
                    captured = true
                    val elapsed = (change.uptimeMillis - down.uptimeMillis).coerceAtLeast(1L)
                    if (distance >= 600.dp.toPx() * elapsed / 1000f) {
                        val action = when {
                            abs(delta.y) >= abs(delta.x) -> MediaFlick.Close
                            delta.x < 0f -> MediaFlick.Next
                            else -> MediaFlick.Previous
                        }
                        onFlick?.invoke(action)
                    }
                }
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
