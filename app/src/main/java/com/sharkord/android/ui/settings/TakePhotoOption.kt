package com.sharkord.android.ui.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.sharkord.android.R
import com.sharkord.android.ui.components.rememberCameraAvailability
import java.io.File
import java.io.IOException

/**
 * Register both result handlers in the settings tab so they can receive a pending
 * result before the sheet is shown or the camera availability check completes.
 *
 * @param onCaptured Receives the temporary image URI after successful capture.
 * @return Click handler that requests permission if needed and launches the system camera.
 */
@Composable
internal fun rememberTakePhotoLauncher(onCaptured: (Uri) -> Unit): () -> Unit {
    val context = LocalContext.current
    var pendingUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    val capture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = pendingUri
        pendingUri = null
        if (success && uri != null) onCaptured(uri)
    }

    fun launchCamera() {
        try {
            // filepaths.xml exposes cacheDir to the system camera through FileProvider.
            val file = File.createTempFile("photo_", ".jpg", context.cacheDir)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            pendingUri = uri
            capture.launch(uri)
            return
        } catch (e: ActivityNotFoundException) {
            // Some devices have a lens but no app that handles image capture.
        } catch (e: SecurityException) {
            // Device policy can prevent camera access even after permission was granted.
        } catch (e: IOException) {
            // The output file could not be created.
        }
        pendingUri = null
        Toast.makeText(context, R.string.camera_unavailable, Toast.LENGTH_SHORT).show()
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera()
    }
    return {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            launchCamera()
        } else {
            permission.launch(Manifest.permission.CAMERA)
        }
    }
}

/**
 * Offers system camera capture when a lens is present.
 *
 * @param color Foreground color shared with the gallery option.
 * @param onClick Click handler from [rememberTakePhotoLauncher].
 */
@Composable
internal fun TakePhotoOption(color: Color, onClick: () -> Unit) {
    if (rememberCameraAvailability()?.hasCamera != true) return
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.CameraAlt, contentDescription = null, tint = color)
        Spacer(modifier = Modifier.width(16.dp))
        Text(stringResource(R.string.settings_takePhoto), color = color)
    }
}
