package com.sharkord.android.ui.components

import android.hardware.camera2.CameraCharacteristics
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
        val cameras = CameraAvailability.fromLensFacings(emptyList())
        assertFalse(cameras.hasCamera)
        assertFalse(cameras.hasFrontOrBack)
        assertFalse(cameras.canSwitch)
        assertNull(cameras.selectLens(preferFront = false))
        assertNull(cameras.selectLens(preferFront = true))
    }

    @Test
    fun externalOnlyAllowsCallsAndSystemCaptureWithoutFrontOrBackSelection() {
        val cameras = CameraAvailability.fromLensFacings(listOf(CameraCharacteristics.LENS_FACING_EXTERNAL))
        assertTrue(cameras.hasCamera)
        assertFalse(cameras.hasFrontOrBack)
        assertFalse(cameras.canSwitch)
        assertNull(cameras.selectLens(preferFront = false))
        assertNull(cameras.selectLens(preferFront = true))
    }

    @Test
    fun externalCameraDoesNotCountAsTheOppositeLens() {
        for (facing in listOf(CameraCharacteristics.LENS_FACING_FRONT, CameraCharacteristics.LENS_FACING_BACK)) {
            val cameras = CameraAvailability.fromLensFacings(listOf(facing, CameraCharacteristics.LENS_FACING_EXTERNAL))
            assertTrue(cameras.hasFrontOrBack)
            assertFalse(cameras.canSwitch)
            assertEquals(facing, cameras.selectLens(preferFront = false))
            assertEquals(facing, cameras.selectLens(preferFront = true))
        }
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
