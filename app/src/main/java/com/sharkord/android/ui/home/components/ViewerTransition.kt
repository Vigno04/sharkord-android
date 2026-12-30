package com.sharkord.android.ui.home.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.sharkord.android.ui.components.ImageCacheManager
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

// Reserve the fitted end of the eased progress for a brief, stationary crossfade.
private const val THUMBNAIL_FADE_RANGE = 0.02f

/**
 * Tracks one attachment by message and file ID so a reused file animates to the correct post.
 * Apply [listModifier] to the chat list and [thumbnailModifier] only to the selected attachment.
 * Scrolling uses list coordinates and drawing uses viewer coordinates.
 *
 * [expandFromAttachment] and [shrinkToAttachment] share a 240 ms animation and its progress.
 * If dismissal interrupts opening, reverse from the current frame. Crop the cached thumbnail
 * without stretching it and hold it at the fitted size during the crossfade to prevent
 * double edges. Only dismissal may scroll the chat to reveal the selected thumbnail.
 *
 * @param opening Start at the thumbnail for a direct tap. Browsing starts at the fitted end.
 * @param thumbnailUrl Cache key for the transition image. A cache miss uses an outline.
 */
internal class ViewerTransition(opening: Boolean = false, private val thumbnailUrl: String? = null) {
    private data class Target(val bounds: Rect, val image: ImageBitmap?)

    private var list: LayoutCoordinates? = null
    private var viewer: LayoutCoordinates? = null
    private var thumbnail: LayoutCoordinates? = null
    var mediaAspect by mutableFloatStateOf(0f)
    private var target by mutableStateOf<Target?>(null)
    // 0 is the full viewer, 1 is the attachment. Reversing preserves the current frame.
    private val progress = Animatable(if (opening) 1f else 0f)
    private val animation = tween<Float>(240)
    var closing by mutableStateOf(false)
        private set

    val listModifier = Modifier.onGloballyPositioned { list = it }
    val thumbnailModifier = Modifier.onGloballyPositioned { thumbnail = it }

    /**
     * Draws the transition and consumes touches during dismissal.
     *
     * @param coveredLeft Width in pixels obscured by the panel within the viewer.
     * @param outlineColor Chat text color used when the thumbnail is unavailable.
     */
    fun Modifier.viewerTransition(coveredLeft: Int, outlineColor: Color) = onGloballyPositioned { viewer = it }
        .pointerInput(this@ViewerTransition) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (closing) event.changes.forEach { it.consume() }
                }
            }
        }
        .drawWithContent {
            val end = target
            val t = progress.value
            if (end?.image != null) {
                drawRect(Color.Black, alpha = 0.95f * (1f - t))
                // Moving one image while both are visible produces a double edge.
                val motion = ((t - THUMBNAIL_FADE_RANGE) / (1f - THUMBNAIL_FADE_RANGE)).coerceAtLeast(0f)
                drawThumbnail(end.image, end.bounds, coveredLeft, motion)
            }
            drawContent()
            if (end != null && end.image == null) {
                val frame = lerp(Rect(Offset.Zero, size), end.bounds, t)
                drawRect(outlineColor, frame.topLeft, frame.size, style = Stroke(2.dp.toPx()))
            }
        }
        .graphicsLayer {
            val fadeRange = if (target?.image == null) 1f else THUMBNAIL_FADE_RANGE
            alpha = (1f - progress.value / fadeRange).coerceIn(0f, 1f)
        }

    private fun DrawScope.drawThumbnail(image: ImageBitmap, end: Rect, coveredLeft: Int, t: Float) {
        val area = Rect(coveredLeft.toFloat(), 0f, size.width, size.height)
        if (area.isEmpty) return
        // The cache may contain a square center crop even for widescreen videos.
        val ratio = mediaAspect.takeIf { it > 0f } ?: (image.width.toFloat() / image.height)
        val fitWidth = minOf(area.width, area.height * ratio)
        val half = Offset(fitWidth / 2f, fitWidth / ratio / 2f)
        val frame = lerp(Rect(area.center - half, area.center + half), end, t)
        // Fill the moving frame without stretching the cached pixels.
        val scale = maxOf(frame.width / image.width, frame.height / image.height)
        val width = (image.width * scale).roundToInt().coerceAtLeast(1)
        val height = (image.height * scale).roundToInt().coerceAtLeast(1)
        val clip = Path().apply { addRoundRect(RoundRect(frame, CornerRadius(8.dp.toPx() * t))) }
        clipPath(clip) {
            drawImage(
                image,
                dstOffset = IntOffset(
                    (frame.center.x - width / 2f).roundToInt(),
                    (frame.center.y - height / 2f).roundToInt()
                ),
                dstSize = IntSize(width, height)
            )
        }
    }

    private fun targetFor(bounds: Rect): Target {
        // Borrow the cached bitmap once per transition. Never decode or fetch during a frame.
        val image = target?.image ?: thumbnailUrl?.let { ImageCacheManager.getCachedImage(it) }
            ?.bitmap?.asImageBitmap()
        return Target(bounds, image)
    }

    fun close() {
        closing = true
    }

    private fun bounds(relativeTo: LayoutCoordinates?): Rect? {
        val child = thumbnail?.takeIf { it.isAttached } ?: return null
        if (relativeTo == null || !relativeTo.isAttached) return null
        return relativeTo.localBoundingBoxOf(child, clipBounds = false).takeUnless { it.isEmpty }
    }

    suspend fun expandFromAttachment() {
        if (progress.value == 0f) return
        // Opening never scrolls the chat. Wait for the selected thumbnail and viewer to lay out.
        withFrameNanos { }
        target = bounds(viewer)?.let(::targetFor)
        if (target == null) {
            progress.snapTo(0f)
            return
        }
        progress.animateTo(0f, animation)
        target = null
    }

    /**
     * Reveals the selected thumbnail before dismissal. Skip the animation if measurement fails.
     *
     * @param state Chat list carrying [listModifier].
     * @param messageId Stable item key used to check whether the post is already visible.
     * @param index Lazy list index of the post, including any leading header items.
     */
    suspend fun shrinkToAttachment(state: LazyListState, messageId: Int, index: Int) {
        // A deleted attachment or a disappearing list must never trap the user in the viewer.
        val destination = withTimeoutOrNull(800) {
            if (state.layoutInfo.visibleItemsInfo.none { it.key == messageId }) {
                if (index !in 0 until state.layoutInfo.totalItemsCount) return@withTimeoutOrNull null
                state.scrollToItem(index)
            }
            withFrameNanos { }
            val frame = bounds(list) ?: return@withTimeoutOrNull null
            val height = state.layoutInfo.viewportSize.height
            val delta = when {
                frame.top < 0 || frame.height > height -> frame.top
                frame.bottom > height -> frame.bottom - height
                else -> 0f
            }
            if (delta != 0f) {
                state.scrollBy(delta)
                withFrameNanos { }
            }
            bounds(viewer)
        } ?: return
        target = targetFor(destination)
        progress.animateTo(1f, animation)
    }
}
