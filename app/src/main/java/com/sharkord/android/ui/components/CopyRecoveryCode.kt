package com.sharkord.android.ui.components

import android.content.ClipData
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.sharkord.android.R
import kotlinx.coroutines.launch

/** Returns a click handler that copies a recovery code and confirms the clipboard update. */
@Composable
internal fun rememberCopyRecoveryCode(): (String) -> Unit {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val copied = stringResource(R.string.common_copied)
    return { code ->
        scope.launch {
            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Recovery code", code)))
            Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
        }
    }
}
