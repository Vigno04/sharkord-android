package com.sharkord.android.ui.home.components

import kotlin.math.min

/**
 * Fit the media and set zoom limits using the space available at the last fit. Pan limits
 * follow the visible frame as the panel slides. Both include the area under the header.
 * All dimensions are in viewer-local pixels.
 *
 * @param width Viewer width before accounting for panel overlap.
 * @param height Viewer height after the scaffold reserves space for system bars.
 * @param mediaWidth Width of the aspect-fitted media before applying the user transform.
 * @param mediaHeight Height of the aspect-fitted media before applying the user transform.
 * @param coveredLeft Width obscured by the panel inside the viewer.
 * @param fitWidth Width available when fitting the media. Defaults to the visible width.
 */
internal data class MediaViewport(
    val width: Int,
    val height: Int,
    val mediaWidth: Float,
    val mediaHeight: Float,
    val coveredLeft: Float = 0f,
    private val fitWidth: Float? = null
) {
    private val visibleWidth = (width - coveredLeft).coerceAtLeast(1f)
    private val visibleHeight = height.toFloat()
    private val fitScale = min((fitWidth ?: visibleWidth) / mediaWidth, visibleHeight / mediaHeight)

    fun fit() = MediaTransform(fitScale, coveredLeft / 2f, 0f)

    /** A panel sliding over the viewer must not shrink the user's zoom range. */
    fun clampScale(scale: Float) = scale.coerceIn(fitScale / 4f, fitScale * 5f)

    /**
     * Center each axis as soon as it fits, even during a pinch. For example, a tall image
     * can still pan vertically while staying centered horizontally. These bounds take
     * priority over keeping the content under the fingers.
     *
     * Stop exactly at each overflowing edge. Even a small extra margin lets an outward
     * flick move the media, which disqualifies the gesture in [MediaTransformState].
     */
    fun constrain(value: MediaTransform): MediaTransform {
        val scale = clampScale(value.scale)
        fun axis(position: Float, media: Float, visible: Float, covered: Float): Float {
            val center = covered / 2f
            // Use the same division as fitScale. Multiplying back can create subpixel overflow.
            if (scale <= visible / media) return center
            val overflow = (media * scale - visible) / 2f
            return position.coerceIn(center - overflow, center + overflow)
        }
        return MediaTransform(
            scale,
            axis(value.translationX, mediaWidth, visibleWidth, coveredLeft),
            axis(value.translationY, mediaHeight, visibleHeight, 0f)
        )
    }
}

internal data class MediaTransform(
    val scale: Float = 1f,
    val translationX: Float = 0f,
    val translationY: Float = 0f
)

/**
 * Keeps the media point under the original centroid aligned with the moving fingers until
 * [MediaViewport.constrain] limits it. Reuse this reference until the pointer count changes.
 * Feeding a clamped translation back into the next frame would shift the pinch anchor.
 *
 * @param start Transform when the current pointer count was established.
 * @param x Initial centroid X in pixels relative to the viewer center.
 * @param y Initial centroid Y in pixels relative to the viewer center.
 * @param span Mean distance from the centroid in pixels. Zero allows translation only.
 */
internal class MediaGestureReference(
    private val start: MediaTransform,
    private val x: Float,
    private val y: Float,
    private val span: Float
) {
    fun transform(currentX: Float, currentY: Float, currentSpan: Float, viewport: MediaViewport): MediaTransform {
        val zoom = if (span > 0f) currentSpan / span else 1f
        val scale = viewport.clampScale(start.scale * zoom)
        val ratio = scale / start.scale
        return viewport.constrain(
            MediaTransform(
                scale,
                currentX + (start.translationX - x) * ratio,
                currentY + (start.translationY - y) * ratio
            )
        )
    }
}
