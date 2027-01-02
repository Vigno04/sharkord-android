package com.sharkord.android.ui.home.components.chat

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.sharkord.android.R
import com.sharkord.android.data.model.FileInfo
import com.sharkord.android.data.network.SharkordClient
import com.sharkord.android.ui.components.AsyncImageState
import com.sharkord.android.ui.components.rememberAsyncImageState
import com.sharkord.android.ui.components.rememberFullImageState
import com.sharkord.android.ui.home.components.CustomVideoPlayer
import com.sharkord.android.ui.home.components.MediaFlick
import com.sharkord.android.ui.home.components.MediaTransformState
import com.sharkord.android.ui.theme.SharkordTheme

/**
 * Keep this composable mounted while browsing. The viewer owns control visibility and
 * the navigation bar until dismissal. Each attachment starts with a fitted transform.
 *
 * @param file Image or video to display.
 * @param onClose Requests dismissal through the host's transition.
 * @param onDownload Downloads the current attachment.
 * @param onShare Shares the current attachment.
 * @param modifier Applied to the viewer root, including any transition drawing.
 * @param isActive Whether the viewer may control Android navigation bar visibility.
 * @param coveredLeft Width in pixels hidden by the panel inside the viewer's left edge.
 * @param messageId Identifies the post when the same file appears in multiple messages.
 * @param onAspectRatioChanged Reports displayed media width divided by height for transitions.
 * @param onBrowse Requests the next attachment for true or the previous one for false.
 *     The host resolves the destination among loaded messages.
 */
@Composable
fun MediaLightboxViewer(
    file: FileInfo,
    onClose: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
    isActive: Boolean = true,
    coveredLeft: Int = 0,
    messageId: Int? = null,
    onAspectRatioChanged: (Float) -> Unit = {},
    onBrowse: (next: Boolean) -> Unit = {}
) {
    // Keep control visibility for the whole viewer session so flicking to another
    // attachment preserves fullscreen browsing. Reset zoom and pan for each attachment,
    // even when two posts share the same file.
    val controlsVisible = remember { mutableStateOf(true) }
    val transform = remember(messageId, file.id) { MediaTransformState(onAspectRatioChanged) }
    SideEffect {
        transform.setCoveredLeft(coveredLeft)
        transform.onFlick = { action ->
            when (action) {
                MediaFlick.Close -> onClose()
                MediaFlick.Next -> onBrowse(true)
                MediaFlick.Previous -> onBrowse(false)
            }
        }
    }
    // The chat stays composed underneath the channel list.
    if (isActive) ViewerNavigationBar(controlsVisible.value)
    val mediaUrl = SharkordClient.getFileUrl(file).orEmpty()
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.95f))
    ) {
        if (file.isImage) {
            val previewState = rememberAsyncImageState(mediaUrl)
            val fullState = rememberFullImageState(mediaUrl)

            Box(
                modifier = with(transform) {
                    Modifier.fillMaxSize().gestures {
                        controlsVisible.value = !controlsVisible.value
                    }
                },
                contentAlignment = Alignment.Center
            ) {
                val painterToDraw = when (fullState) {
                    is AsyncImageState.Success -> fullState.painter
                    else -> (previewState as? AsyncImageState.Success)?.painter
                }

                if (painterToDraw != null) {
                    val intrinsic = painterToDraw.intrinsicSize
                    if (intrinsic.isSpecified && intrinsic.height > 0f) {
                        SideEffect { transform.setAspectRatio(intrinsic.width / intrinsic.height) }
                    }
                    val isBlurred = fullState !is AsyncImageState.Success
                    val blurModifier = if (isBlurred) Modifier.blur(
                        radius = 16.dp,
                        edgeTreatment = BlurredEdgeTreatment.Unbounded
                    ) else Modifier

                    Image(
                        painter = painterToDraw,
                        contentDescription = file.displayName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(transform.mediaLayer)
                            .then(blurModifier)
                    )
                }

                if (fullState is AsyncImageState.Loading) {
                    CircularProgressIndicator(color = SharkordTheme.colors.accentColor)
                } else if (fullState is AsyncImageState.Failure && previewState !is AsyncImageState.Success) {
                    Text(text = stringResource(id = R.string.chat_failedLoadImage), color = SharkordTheme.colors.foregroundText)
                }
            }
        } else if (file.isVideo) {
            key(messageId, file.id) {
                CustomVideoPlayer(
                    videoUrl = mediaUrl,
                    autoPlay = true,
                    transform = transform,
                    viewerControls = controlsVisible,
                    onFullscreenClick = onClose,
                    modifier = Modifier.fillMaxSize()
                )
            }
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(text = stringResource(id = R.string.chat_unsupportedMediaType), color = SharkordTheme.colors.foregroundText, fontSize = 16.sp)
            }
        }

        if (controlsVisible.value) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.4f))
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.5f))
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                }

                Text(
                    text = file.displayName,
                    color = Color.White,
                    fontSize = 14.sp,
                    maxLines = 1,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 16.dp)
                )

                Row {
                    IconButton(
                        onClick = onShare,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.5f))
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "Share", tint = Color.White)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    IconButton(
                        onClick = onDownload,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.5f))
                    ) {
                        Icon(Icons.Default.Download, contentDescription = "Download", tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewerNavigationBar(visible: Boolean) {
    val view = LocalView.current
    if (visible) return
    val controller = remember(view) {
        view.context.findActivity()?.window?.let { window ->
            WindowCompat.getInsetsController(window, view)
        }
    } ?: return
    DisposableEffect(view) {
        val behavior = controller.systemBarsBehavior
        val bars = WindowInsetsCompat.Type.navigationBars()
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(bars)
        onDispose {
            controller.show(bars)
            controller.systemBarsBehavior = behavior
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
