package com.sharkord.android.ui.components

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.getSystemService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Built-in lens directions available to the app. Multiple lenses on one side count as one. */
internal data class CameraAvailability(val front: Boolean, val back: Boolean) {
    companion object {
        val None = CameraAvailability(front = false, back = false)
    }

    val hasCamera get() = front || back
    val canSwitch get() = front && back

    /** Prefer the rear camera for attachments, falling back to the only available lens. */
    fun selectLens(preferFront: Boolean): Int? = when {
        front && (preferFront || !back) -> CameraSelector.LENS_FACING_FRONT
        back -> CameraSelector.LENS_FACING_BACK
        else -> null
    }
}

/**
 * Enumerate lenses before offering camera actions or requesting permissions.
 * PackageManager can advertise cameras that the device does not actually expose.
 *
 * @return null while the check is pending, or [CameraAvailability.None] if no lens is accessible.
 */
@Composable
internal fun rememberCameraAvailability(): CameraAvailability? {
    val context = LocalContext.current
    return produceState<CameraAvailability?>(null, context) {
        value = withContext(Dispatchers.IO) {
            val manager = context.getSystemService<CameraManager>() ?: return@withContext CameraAvailability.None
            val ids = try {
                manager.cameraIdList
            } catch (e: Exception) {
                Log.w("CameraAvailability", "Cannot list cameras", e)
                return@withContext CameraAvailability.None
            }
            val facings = ids.mapNotNull { id ->
                try {
                    manager.getCameraCharacteristics(id)[CameraCharacteristics.LENS_FACING]
                } catch (e: Exception) {
                    Log.w("CameraAvailability", "Cannot inspect camera $id", e)
                    null
                }
            }
            CameraAvailability(
                front = CameraCharacteristics.LENS_FACING_FRONT in facings,
                back = CameraCharacteristics.LENS_FACING_BACK in facings
            )
        }
    }.value
}
