package com.sharkord.android.ui.components

import android.content.ClipData
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import com.sharkord.android.R
import kotlinx.coroutines.launch

/** Returns a click handler that copies a recovery code and confirms the clipboard update. */
@Composable
internal fun rememberCopyRecoveryCode(): (String) -> Unit {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val copied = stringResource(R.string.common_copied)
    return { code ->
        scope.launch {
            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Recovery code", code)))
            android.widget.Toast.makeText(context, copied, android.widget.Toast.LENGTH_SHORT).show()
        }
    }
}
