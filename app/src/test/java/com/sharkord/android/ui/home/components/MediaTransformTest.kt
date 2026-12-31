package com.sharkord.android.ui.home.components

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaTransformTest {
    private val screen = MediaViewport(400, 600, 400f, 600f)

    @Test
    fun fitUsesTheLimitingVisibleAxisAndCentersOnBothAxes() {
        assertEquals(MediaTransform(), screen.fit())
        val viewport = screen.copy(coveredLeft = 100f)
        assertEquals(MediaTransform(0.75f, 50f, 0f), viewport.fit())
        assertEquals(MediaTransform(1f, 50f, 0f), viewport.copy(mediaWidth = 200f).fit())
        assertEquals(MediaTransform(0.25f, 150f, 0f), viewport.copy(coveredLeft = 300f).fit())
    }

    @Test
    fun roundingAtExactFitDoesNotTurnAFlickIntoAPan() {
        val viewport = MediaViewport(1035, 600, 1035f, 400f, coveredLeft = 112f)
        val fit = viewport.fit()
        val drag = MediaGestureReference(fit, 0f, 0f, 0f)
        assertEquals(fit, drag.transform(200f, 12f, 0f, viewport))
    }

    @Test
    fun offCenterPinchTracksTheOriginalPointEvenAfterHittingAnEdge() {
        val ref = MediaGestureReference(MediaTransform(2f, 10f, -10f), 40f, -30f, 100f)
        assertEquals(MediaTransform(4f, -15f, 20f), ref.transform(45f, -20f, 200f, screen))
        assertEquals(5f, ref.transform(900f, -20f, 500f, screen).scale)
        assertEquals(MediaTransform(2f, 10f, -10f), ref.transform(40f, -30f, 100f, screen))
    }

    @Test
    fun panStopsAtTheMediaEdgesOutsideThePanel() {
        val viewport = screen.copy(coveredLeft = 100f)
        val result = viewport.constrain(MediaTransform(2f, 2000f, -2000f))
        assertEquals(MediaTransform(2f, 300f, -300f), result)
        val edge = MediaGestureReference(result, 0f, 0f, 0f)
        assertEquals(result, edge.transform(100f, -20f, 0f, viewport))
        assertEquals(MediaTransform(0.1875f, 50f, 0f), viewport.constrain(MediaTransform(0.1f, 80f, -100f)))
    }

    @Test
    fun centerEachFittingAxisIncludingExactFit() {
        val landscape = screen.copy(mediaHeight = 200f)
        val portrait = screen.copy(mediaWidth = 200f)
        val drag = MediaTransform(2f, 500f, -500f)
        assertEquals(MediaTransform(2f, 200f, 0f), landscape.constrain(drag))
        assertEquals(MediaTransform(2f, 0f, -300f), portrait.constrain(drag))
    }

    @Test
    fun pinchLimitsAreOneQuarterAndFiveTimesTheVisibleFit() {
        for (viewport in listOf(screen, screen.copy(coveredLeft = 100f), screen.copy(coveredLeft = 300f))) {
            val fit = viewport.fit()
            val pinch = MediaGestureReference(fit, fit.translationX, 0f, 100f)
            assertEquals(fit.copy(scale = fit.scale / 4f), pinch.transform(80f, 70f, 10f, viewport))
            assertEquals(fit.copy(scale = fit.scale * 5f), pinch.transform(fit.translationX, 0f, 600f, viewport))
            assertEquals(fit, pinch.transform(fit.translationX, 0f, 100f, viewport))
        }
    }
}
