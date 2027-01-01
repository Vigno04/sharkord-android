package com.sharkord.android.ui.home.components

import android.net.Uri
import android.view.View
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.RepeatOneOn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.sharkord.android.R
import com.sharkord.android.data.network.SharkordMediaDataSource
import com.sharkord.android.ui.theme.SharkordTheme
import kotlinx.coroutines.delay

@UnstableApi
object SharedExoPlayerManager {
    private val players = mutableMapOf<String, ExoPlayer>()
    private val refCounts = mutableMapOf<String, Int>()

    /**
     * Acquires one reference to the player for [url]. Pair each acquisition with
     * [releasePlayer] using the returned instance so a retry cannot release its replacement.
     *
     * @param context Context used to create the media source and player.
     * @param url Media URL shared by the inline player and viewer.
     * @param autoPlay Sets playWhenReady only when creating a player. Attaching another
     *     surface preserves the current playback position and pause state.
     */
    fun getPlayer(context: android.content.Context, url: String, autoPlay: Boolean = false): ExoPlayer {
        refCounts[url] = (refCounts[url] ?: 0) + 1
        return players.getOrPut(url) {
            val mediaSourceFactory = DefaultMediaSourceFactory(
                SharkordMediaDataSource.createDataSourceFactory(context)
            )
            ExoPlayer.Builder(context.applicationContext)
                .setMediaSourceFactory(mediaSourceFactory)
                .build()
                .apply {
                    val audioAttributes = AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build()
                    setAudioAttributes(audioAttributes, true)
                    setMediaItem(MediaItem.fromUri(Uri.parse(url)))
                    // An inline view attaching during dismissal must preserve the viewer's pause.
                    playWhenReady = autoPlay
                    prepare()
                }
        }
    }

    fun evictPlayer(url: String) {
        players.remove(url)?.release()
        refCounts.remove(url)
    }

    fun releasePlayer(url: String, player: ExoPlayer? = null) {
        if (player != null && players[url] !== player) {
            return
        }
        val count = (refCounts[url] ?: 0) - 1
        if (count <= 0) {
            players.remove(url)?.release()
            refCounts.remove(url)
        } else {
            refCounts[url] = count
        }
    }
}

/**
 * Keeps a viewer video alive across images in its post even when the lazy chat list has
 * no inline surface for it. Hold one reference outside the per-attachment composition so
 * switching surfaces never releases the last reference. Release it when the viewer closes,
 * another video is selected or the user leaves the post.
 *
 * @param videoUrl URL shared by the viewer and the inline player.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun RetainViewerPlayer(videoUrl: String) {
    val context = LocalContext.current
    val player = remember(videoUrl) { SharedExoPlayerManager.getPlayer(context, videoUrl, autoPlay = true) }
    DisposableEffect(player) {
        onDispose { SharedExoPlayerManager.releasePlayer(videoUrl, player) }
    }
    PauseOnBackground(player)
}

@Composable
private fun PauseOnBackground(exoPlayer: ExoPlayer) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                exoPlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
}

/**
 * Plays a chat video inline or in the viewer. Both surfaces share playback by URL.
 * Repeat one belongs to the shared player and resets when its last reference is released.
 *
 * @param videoUrl Media URL used to acquire the shared player.
 * @param modifier Applied to the container for video and playback controls.
 * @param autoPlay Whether a newly created player should start playing when ready.
 * @param isOverlayActive True on the inline instance while the viewer owns the video
 *     surface. The inline instance detaches its surface and retains its player reference.
 * @param transform Viewer gesture state. Only the video surface scales and pans.
 *     Pass null for inline playback.
 * @param onControlsVisibilityChanged Reports initial visibility and subsequent changes,
 *     including automatic hiding, so the viewer can synchronize its header and navigation.
 * @param onFullscreenClick Handles the fullscreen button, omitted when this callback is null.
 * @param onReturnToThumbnail Requests a return to the thumbnail after a minute of inactivity
 *     while playback is stopped and no error is shown.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun CustomVideoPlayer(
    videoUrl: String,
    modifier: Modifier = Modifier,
    autoPlay: Boolean = false,
    isOverlayActive: Boolean = false,
    transform: MediaTransformState? = null,
    onControlsVisibilityChanged: ((Boolean) -> Unit)? = null,
    onFullscreenClick: (() -> Unit)? = null,
    onReturnToThumbnail: (() -> Unit)? = null
) {
    val context = LocalContext.current
    var retryCount by remember(videoUrl) { mutableIntStateOf(0) }
    val exoPlayer = remember(videoUrl, retryCount) {
        SharedExoPlayerManager.getPlayer(context, videoUrl, autoPlay)
    }
    var isPlaying by remember(exoPlayer) { mutableStateOf(exoPlayer.isPlaying) }
    var repeatOne by remember(exoPlayer) { mutableStateOf(exoPlayer.repeatMode == Player.REPEAT_MODE_ONE) }
    var isPrepared by remember(videoUrl) { mutableStateOf(false) }
    var isBuffering by remember(videoUrl) { mutableStateOf(true) }
    var hasError by remember(videoUrl) { mutableStateOf(false) }
    var duration by remember(videoUrl) { mutableLongStateOf(0L) }
    var currentPosition by remember(videoUrl) { mutableLongStateOf(0L) }
    var bufferedPosition by remember(videoUrl) { mutableLongStateOf(0L) }
    var isSeeking by remember(videoUrl) { mutableStateOf(false) }
    var seekFraction by remember(videoUrl) { mutableFloatStateOf(0f) }
    var showControls by remember(videoUrl) { mutableStateOf(true) }
    var playerViewRef by remember(videoUrl) { mutableStateOf<PlayerView?>(null) }
    var ambientTopColor by remember(videoUrl) { mutableStateOf(Color(0xFF141418)) }
    var ambientCenterColor by remember(videoUrl) { mutableStateOf(Color(0xFF0E0E12)) }
    var ambientBottomColor by remember(videoUrl) { mutableStateOf(Color(0xFF141418)) }

    val animatedTop by animateColorAsState(ambientTopColor, tween(450), label = "ambientTop")
    val animatedCenter by animateColorAsState(ambientCenterColor, tween(450), label = "ambientCenter")
    val animatedBottom by animateColorAsState(ambientBottomColor, tween(450), label = "ambientBottom")

    // Sample video frame colors from TextureView periodically to paint a YouTube-style ambient glow
    // behind letterbox/pillarbox margins instead of solid black bars.
    LaunchedEffect(playerViewRef, isPlaying, isPrepared, isOverlayActive) {
        if (isOverlayActive || !isPrepared) return@LaunchedEffect
        val view = playerViewRef ?: return@LaunchedEffect
        while (true) {
            val textureView = view.videoSurfaceView as? android.view.TextureView
            val bmp = try {
                if (textureView != null && textureView.isAvailable && textureView.width > 0 && textureView.height > 0) {
                    textureView.getBitmap(16, 16)
                } else null
            } catch (_: Exception) {
                null
            }
            if (bmp != null) {
                try {
                    val palette = sampleAmbientColors(bmp)
                    ambientTopColor = palette.first
                    ambientCenterColor = palette.second
                    ambientBottomColor = palette.third
                } finally {
                    bmp.recycle()
                }
            }
            if (!isPlaying) break
            delay(400)
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> isBuffering = true
                    Player.STATE_READY -> {
                        isBuffering = false
                        hasError = false
                        isPrepared = true
                        duration = exoPlayer.duration.coerceAtLeast(0L)
                        bufferedPosition = exoPlayer.bufferedPosition.coerceAtLeast(0L)
                    }
                    Player.STATE_ENDED -> {
                        isBuffering = false
                        isPlaying = false
                        showControls = true
                        currentPosition = 0L
                        exoPlayer.seekTo(0L)
                        exoPlayer.playWhenReady = false
                    }
                    Player.STATE_IDLE -> isBuffering = false
                }
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                repeatOne = repeatMode == Player.REPEAT_MODE_ONE
            }

            override fun onIsPlayingChanged(isPlayingState: Boolean) {
                isPlaying = isPlayingState
                if (isPlayingState) isBuffering = false
            }

            override fun onPlayerError(error: PlaybackException) {
                android.util.Log.e("CustomVideoPlayer", "ExoPlayer error", error)
                isBuffering = false
                isPlaying = false
                hasError = true
                showControls = true
            }
        }
        exoPlayer.addListener(listener)
        // Initialize state
        repeatOne = exoPlayer.repeatMode == Player.REPEAT_MODE_ONE
        isPlaying = exoPlayer.isPlaying
        isPrepared = exoPlayer.playbackState == Player.STATE_READY
        isBuffering = exoPlayer.playbackState == Player.STATE_BUFFERING
        hasError = exoPlayer.playerError != null
        duration = exoPlayer.duration.coerceAtLeast(0L)
        currentPosition = exoPlayer.currentPosition.coerceAtLeast(0L)
        bufferedPosition = exoPlayer.bufferedPosition.coerceAtLeast(0L)

        onDispose {
            exoPlayer.removeListener(listener)
            SharedExoPlayerManager.releasePlayer(videoUrl, exoPlayer)
        }
    }

    PauseOnBackground(exoPlayer)

    LaunchedEffect(isPlaying, showControls, isSeeking) {
        if (isPlaying && showControls && !isSeeking) {
            delay(2800)
            showControls = false
        }
    }

    LaunchedEffect(isPlaying, isSeeking) {
        while (isPlaying && !isSeeking) {
            currentPosition = exoPlayer.currentPosition.coerceAtLeast(0L)
            bufferedPosition = exoPlayer.bufferedPosition.coerceAtLeast(0L)
            delay(150)
        }
    }

    LaunchedEffect(isPlaying, currentPosition, hasError) {
        if (!isPlaying && !hasError) {
            delay(60_000)
            onReturnToThumbnail?.invoke()
        }
    }

    val playPauseToggle: () -> Unit = {
        if (isPlaying) {
            exoPlayer.pause()
            showControls = true
        } else {
            exoPlayer.play()
        }
    }

    val formatTime = { ms: Long ->
        val totalSeconds = (ms.coerceAtLeast(0L)) / 1000
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        String.format("%d:%02d", minutes, seconds)
    }

    val accentColor = SharkordTheme.colors.accentColor
    val displayedProgress = when {
        isSeeking -> seekFraction
        duration > 0L -> (currentPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        else -> 0f
    }
    val bufferedProgress = if (duration > 0L) {
        (bufferedPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    } else 0f

    // Use the actual fitted surface, including rotation and pixel aspect corrections.
    val surface = playerViewRef?.videoSurfaceView
    DisposableEffect(surface, transform, isPrepared) {
        // Before preparation the surface can still be the size of the entire viewer.
        if (!isPrepared || surface == null || transform == null) return@DisposableEffect onDispose {}
        fun update() {
            if (surface.height > 0) transform.setAspectRatio(surface.width.toFloat() / surface.height)
        }
        val listener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> update() }
        surface.addOnLayoutChangeListener(listener)
        update()
        onDispose { surface.removeOnLayoutChangeListener(listener) }
    }

    val onTap = { showControls = !showControls }
    val container = modifier.background(Color(0xFF0D0D10))
    Box(
        modifier = if (transform == null) {
            container.clickable(onClick = onTap)
        } else {
            with(transform) { container.gestures(video = true, onTap = onTap) }
        },
        contentAlignment = Alignment.Center
    ) {
        // Living ambient gradient backdrop sampled from the video frame
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(animatedTop, animatedCenter, animatedBottom)
                )
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        animatedCenter.copy(alpha = 0.55f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = size.maxDimension * 0.72f
                )
            )
        }

        AndroidView(
            factory = { ctx ->
                // AndroidView's factory provides no parent. Compose sizes the PlayerView with fillMaxSize().
                @Suppress("InflateParams")
                val view = android.view.LayoutInflater.from(ctx)
                    .inflate(com.sharkord.android.R.layout.view_custom_player, null, false) as PlayerView
                view.setBackgroundColor(android.graphics.Color.TRANSPARENT)
                view.setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                view.player = if (isOverlayActive) null else exoPlayer
                playerViewRef = view
                view
            },
            update = { view ->
                playerViewRef = view
                val targetPlayer = if (isOverlayActive) null else exoPlayer
                if (view.player != targetPlayer) {
                    view.player = targetPlayer
                }
            },
            modifier = Modifier.fillMaxSize().then(transform?.mediaLayer ?: Modifier)
        )

        val controlsVisible = showControls || !isPlaying || isBuffering || hasError || isSeeking
        LaunchedEffect(videoUrl, controlsVisible) {
            onControlsVisibilityChanged?.invoke(controlsVisible)
        }
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Soft dim while controls are open
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = if (hasError) 0.45f else 0.18f))
                )

                // Center action: retry, buffering spinner, or play/pause pill
                when {
                    hasError -> {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    hasError = false
                                    isBuffering = true
                                    SharedExoPlayerManager.evictPlayer(videoUrl)
                                    retryCount++
                                }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.6f))
                                    .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Retry",
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Tap to retry",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    isBuffering && !isPlaying -> {
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.52f))
                                .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    else -> {
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.52f))
                                .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                                .clickable { playPauseToggle() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                }

                // Bottom gradient scrim, timeline and playback controls
                if (isPrepared && !hasError) {
                    val shownMs = if (isSeeking) (seekFraction * duration).toLong() else currentPosition
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                                )
                            )
                            .padding(start = 10.dp, end = 8.dp, top = 20.dp, bottom = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = formatTime(shownMs),
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(modifier = Modifier.width(8.dp))

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(22.dp)
                                    .then(transform?.seekBar ?: Modifier)
                                    .pointerInput(duration) {
                                        if (duration <= 0L) return@pointerInput
                                        detectTapGestures { offset ->
                                            val ratio = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            val newPos = (ratio * duration).toLong()
                                            currentPosition = newPos
                                            exoPlayer.seekTo(newPos)
                                            showControls = true
                                        }
                                    }
                                    .pointerInput(duration) {
                                        if (duration <= 0L) return@pointerInput
                                        detectHorizontalDragGestures(
                                            onDragStart = { offset ->
                                                isSeeking = true
                                                seekFraction = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            },
                                            onHorizontalDrag = { change, _ ->
                                                change.consume()
                                                seekFraction = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            },
                                            onDragEnd = {
                                                val newPos = (seekFraction * duration).toLong()
                                                currentPosition = newPos
                                                exoPlayer.seekTo(newPos)
                                                isSeeking = false
                                            },
                                            onDragCancel = {
                                                isSeeking = false
                                            }
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val trackHeight = if (isSeeking) 4.5.dp.toPx() else 3.5.dp.toPx()
                                    val thumbRadius = if (isSeeking) 7.dp.toPx() else 5.dp.toPx()
                                    val centerY = size.height / 2f
                                    val usableWidth = (size.width - thumbRadius * 2).coerceAtLeast(0f)
                                    val startX = thumbRadius
                                    val activeX = startX + usableWidth * displayedProgress
                                    val bufferedX = startX + usableWidth * bufferedProgress
                                    val radius = CornerRadius(trackHeight / 2f, trackHeight / 2f)

                                    // Track background
                                    drawRoundRect(
                                        color = Color.White.copy(alpha = 0.24f),
                                        topLeft = Offset(startX, centerY - trackHeight / 2f),
                                        size = Size(usableWidth, trackHeight),
                                        cornerRadius = radius
                                    )
                                    // Buffered range
                                    if (bufferedX > startX) {
                                        drawRoundRect(
                                            color = Color.White.copy(alpha = 0.42f),
                                            topLeft = Offset(startX, centerY - trackHeight / 2f),
                                            size = Size((bufferedX - startX).coerceAtLeast(0f), trackHeight),
                                            cornerRadius = radius
                                        )
                                    }
                                    // Active progress
                                    if (activeX > startX) {
                                        drawRoundRect(
                                            color = accentColor,
                                            topLeft = Offset(startX, centerY - trackHeight / 2f),
                                            size = Size((activeX - startX).coerceAtLeast(0f), trackHeight),
                                            cornerRadius = radius
                                        )
                                    }
                                    // Thumb
                                    drawCircle(
                                        color = Color.White,
                                        radius = thumbRadius,
                                        center = Offset(activeX, centerY)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = formatTime(duration),
                                color = Color.White.copy(alpha = 0.78f),
                                fontSize = 11.sp
                            )

                            Spacer(modifier = Modifier.width(4.dp))
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .toggleable(value = repeatOne, role = Role.Checkbox) { enabled ->
                                        exoPlayer.repeatMode = if (enabled) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (repeatOne) Icons.Default.RepeatOneOn else Icons.Default.RepeatOne,
                                    contentDescription = stringResource(R.string.chat_repeatOne),
                                    tint = if (repeatOne) Color.White else Color.White.copy(alpha = 0.78f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            if (onFullscreenClick != null) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .clickable { onFullscreenClick() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (isOverlayActive) Icons.Default.Close else Icons.Default.Fullscreen,
                                        contentDescription = if (isOverlayActive) "Exit Fullscreen" else "Fullscreen",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Samples top, middle, and bottom region averages from a small downscaled video frame bitmap
 * and softens them so they sit harmoniously behind letterboxed/pillarboxed video edges.
 */
private fun sampleAmbientColors(bitmap: android.graphics.Bitmap): Triple<Color, Color, Color> {
    val w = bitmap.width
    val h = bitmap.height
    fun avgBand(startY: Int, endY: Int): Color {
        var r = 0L
        var g = 0L
        var b = 0L
        var count = 0L
        val y0 = startY.coerceIn(0, h - 1)
        val y1 = endY.coerceIn(y0 + 1, h)
        for (y in y0 until y1) {
            for (x in 0 until w) {
                val px = bitmap.getPixel(x, y)
                r += android.graphics.Color.red(px)
                g += android.graphics.Color.green(px)
                b += android.graphics.Color.blue(px)
                count++
            }
        }
        if (count == 0L) return Color(0xFF141418)
        val scale = 0.62f
        val rf = (r.toFloat() / count / 255f * scale).coerceIn(0f, 1f)
        val gf = (g.toFloat() / count / 255f * scale).coerceIn(0f, 1f)
        val bf = (b.toFloat() / count / 255f * scale).coerceIn(0f, 1f)
        return Color(rf, gf, bf, 1f)
    }

    val top = avgBand(0, (h * 0.35f).toInt())
    val mid = avgBand((h * 0.30f).toInt(), (h * 0.70f).toInt())
    val bottom = avgBand((h * 0.65f).toInt(), h)
    return Triple(top, mid, bottom)
}
