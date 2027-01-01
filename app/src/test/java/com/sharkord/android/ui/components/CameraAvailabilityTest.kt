package com.sharkord.android.ui.components

import androidx.camera.core.CameraSelector.LENS_FACING_BACK
import androidx.camera.core.CameraSelector.LENS_FACING_FRONT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class CameraAvailabilityTest {
    @Test
    fun noCameraHidesCaptureAndHasNoFallback() {
        val cameras = CameraAvailability(front = false, back = false)
        assertFalse(cameras.hasCamera)
        assertFalse(cameras.canSwitch)
        assertNull(cameras.selectLens(preferFront = false))
        assertNull(cameras.selectLens(preferFront = true))
    }

    @Test
    fun frontOnlyUsesFrontWithoutSwitching() {
        val cameras = CameraAvailability(front = true, back = false)
        assertTrue(cameras.hasCamera)
        assertFalse(cameras.canSwitch)
        assertEquals(LENS_FACING_FRONT, cameras.selectLens(preferFront = false))
        assertEquals(LENS_FACING_FRONT, cameras.selectLens(preferFront = true))
    }

    @Test
    fun backOnlyUsesBackWithoutSwitching() {
        val cameras = CameraAvailability(front = false, back = true)
        assertTrue(cameras.hasCamera)
        assertFalse(cameras.canSwitch)
        assertEquals(LENS_FACING_BACK, cameras.selectLens(preferFront = false))
        assertEquals(LENS_FACING_BACK, cameras.selectLens(preferFront = true))
    }

    @Test
    fun bothLensesAllowSwitching() {
        val cameras = CameraAvailability(front = true, back = true)
        assertTrue(cameras.canSwitch)
        assertEquals(LENS_FACING_BACK, cameras.selectLens(preferFront = false))
        assertEquals(LENS_FACING_FRONT, cameras.selectLens(preferFront = true))
    }
}
