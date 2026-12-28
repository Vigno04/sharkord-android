package com.sharkord.android.ui.home.components

import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.video.VideoRendererEventListener
import com.sharkord.android.data.network.SharkordMediaDataSource
import com.sharkord.android.ui.theme.SharkordTheme
import kotlinx.coroutines.delay

object AudioMetadataCache {
    val durationCache = java.util.concurrent.ConcurrentHashMap<String, Long>()
}

@OptIn(UnstableApi::class)
@Composable
fun AudioPlayer(
    audioUrl: String,
    modifier: Modifier = Modifier,
    fileName: String? = null
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var exoPlayer by remember(audioUrl) { mutableStateOf<ExoPlayer?>(null) }
    var isPlaying by remember(audioUrl) { mutableStateOf(false) }
    var isBuffering by remember(audioUrl) { mutableStateOf(false) }
    var hasError by remember(audioUrl) { mutableStateOf(false) }
    var duration by remember(audioUrl) { mutableLongStateOf(0L) }
    var currentPosition by remember(audioUrl) { mutableLongStateOf(0L) }
    var isPrepared by remember(audioUrl) { mutableStateOf(false) }
    var isSeeking by remember(audioUrl) { mutableStateOf(false) }
    var seekFraction by remember(audioUrl) { mutableFloatStateOf(0f) }

    val displayLabel = remember(fileName, audioUrl) {
        val rawName = fileName?.takeIf { it.isNotBlank() }
            ?: audioUrl.substringBefore('?').substringAfterLast('/')
        if (rawName.startsWith("voice_note_", ignoreCase = true)) {
            "Voice message"
        } else {
            rawName.ifBlank { "Audio" }
        }
    }

    DisposableEffect(audioUrl) {
        onDispose {
            exoPlayer?.release()
            exoPlayer = null
        }
    }

    LaunchedEffect(audioUrl) {
        if (duration == 0L) {
            val cached = AudioMetadataCache.durationCache[audioUrl]
            if (cached != null) {
                duration = cached
            } else {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    var retriever: android.media.MediaMetadataRetriever? = null
                    try {
                        retriever = android.media.MediaMetadataRetriever()
                        val headers = SharkordMediaDataSource.buildMediaHeaders(audioUrl)
                        retriever.setDataSource(audioUrl, headers)
                        val timeString = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                        val parsed = timeString?.toLongOrNull()
                        if (parsed != null && parsed > 0) {
                            duration = parsed
                            AudioMetadataCache.durationCache[audioUrl] = parsed
                        }
                    } catch (_: Exception) {
                        Log.d("AudioPlayer", "Could not retrieve metadata duration")
                    } finally {
                        try {
                            retriever?.release()
                        } catch (_: Exception) {}
                    }
                }
            }
        }
    }

    val playPauseAction: () -> Unit = {
        val existing = exoPlayer
        if (existing == null || hasError) {
            existing?.release()
            hasError = false
            isBuffering = true
            isPrepared = false

            val renderersFactory = object : DefaultRenderersFactory(context) {
                override fun buildVideoRenderers(
                    context: android.content.Context,
                    extensionRendererMode: Int,
                    mediaCodecSelector: MediaCodecSelector,
                    enableDecoderFallback: Boolean,
                    eventHandler: android.os.Handler,
                    eventListener: VideoRendererEventListener,
                    allowedVideoJoiningTimeMs: Long,
                    out: java.util.ArrayList<Renderer>
                ) {
                    // Audio-only player: skip video renderers to avoid unnecessary codec queries.
                }
            }
            val mediaSourceFactory = DefaultMediaSourceFactory(SharkordMediaDataSource.createDataSourceFactory(context))
            val player = ExoPlayer.Builder(context, renderersFactory)
                .setMediaSourceFactory(mediaSourceFactory)
                .build()
                .apply {
                    val attributes = AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                        .build()
                    setAudioAttributes(attributes, true)
                    setMediaItem(MediaItem.fromUri(android.net.Uri.parse(audioUrl)))

                    addListener(object : Player.Listener {
                        override fun onPlaybackStateChanged(state: Int) {
                            when (state) {
                                Player.STATE_BUFFERING -> isBuffering = true
                                Player.STATE_READY -> {
                                    isBuffering = false
                                    isPrepared = true
                                    val d = this@apply.duration.coerceAtLeast(0L)
                                    if (d > 0) {
                                        duration = d
                                        AudioMetadataCache.durationCache[audioUrl] = d
                                    }
                                }
                                Player.STATE_ENDED -> {
                                    isBuffering = false
                                    isPlaying = false
                                    currentPosition = 0L
                                    seekTo(0)
                                    playWhenReady = false
                                }
                                Player.STATE_IDLE -> {
                                    isBuffering = false
                                }
                            }
                        }

                        override fun onIsPlayingChanged(isPlayingState: Boolean) {
                            isPlaying = isPlayingState
                            if (isPlayingState) isBuffering = false
                        }

                        override fun onPlayerError(error: PlaybackException) {
                            Log.e("AudioPlayer", "ExoPlayer error", error)
                            isBuffering = false
                            isPlaying = false
                            isPrepared = false
                            hasError = true
                            release()
                            if (exoPlayer === this@apply) {
                                exoPlayer = null
                            }
                        }
                    })
                    prepare()
                    play()
                }
            exoPlayer = player
        } else {
            if (isPlaying) {
                existing.pause()
            } else {
                existing.play()
            }
        }
    }

    // Playback progress loop
    LaunchedEffect(isPlaying, isSeeking) {
        if (isPlaying && !isSeeking) {
            while (isPlaying && !isSeeking && exoPlayer != null) {
                currentPosition = exoPlayer?.currentPosition ?: 0L
                delay(150)
            }
        }
    }

    val formatTime = { ms: Long ->
        val totalSeconds = (ms.coerceAtLeast(0L)) / 1000
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        String.format("%d:%02d", minutes, seconds)
    }

    val sensorManager = remember { context.getSystemService(android.content.Context.SENSOR_SERVICE) as android.hardware.SensorManager }
    val audioManager = remember { context.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager }
    val powerManager = remember { context.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager }
    val proximitySensor = remember { sensorManager.getDefaultSensor(android.hardware.Sensor.TYPE_PROXIMITY) }

    val wakeLock = remember {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
            powerManager.newWakeLock(android.os.PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "Sharkord:AudioPlayerProximity")
        } else {
            null
        }
    }

    var isNear by remember { mutableStateOf(false) }

    val onPausePlayback = rememberUpdatedState {
        val player = exoPlayer
        if (player != null && isPrepared && isPlaying) {
            player.pause()
        }
    }

    val sensorEventListener = remember {
        object : android.hardware.SensorEventListener {
            override fun onSensorChanged(event: android.hardware.SensorEvent?) {
                if (event?.sensor?.type == android.hardware.Sensor.TYPE_PROXIMITY) {
                    val distance = event.values[0]
                    val maxRange = proximitySensor?.maximumRange ?: 5f
                    val near = distance < maxRange && distance < 5f
                    if (isNear != near) {
                        isNear = near
                        if (near) {
                            audioManager.mode = android.media.AudioManager.MODE_IN_COMMUNICATION
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                                val earpiece = audioManager.availableCommunicationDevices.firstOrNull {
                                    it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                                }
                                if (earpiece != null) {
                                    audioManager.setCommunicationDevice(earpiece)
                                } else {
                                    audioManager.clearCommunicationDevice()
                                }
                            }
                            @Suppress("DEPRECATION")
                            audioManager.isSpeakerphoneOn = false
                        } else {
                            audioManager.mode = android.media.AudioManager.MODE_NORMAL
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                                audioManager.clearCommunicationDevice()
                            }
                            @Suppress("DEPRECATION")
                            audioManager.isSpeakerphoneOn = true
                            onPausePlayback.value()
                        }
                    }
                }
            }

            override fun onAccuracyChanged(sensor: android.hardware.Sensor?, accuracy: Int) {}
        }
    }

    if (isPlaying) {
        DisposableEffect(Unit) {
            proximitySensor?.let {
                sensorManager.registerListener(sensorEventListener, it, android.hardware.SensorManager.SENSOR_DELAY_NORMAL)
            }
            try {
                wakeLock?.takeIf { !it.isHeld }?.acquire()
            } catch (e: Exception) {
                Log.e("AudioPlayer", "WakeLock acquire failed", e)
            }

            onDispose {
                sensorManager.unregisterListener(sensorEventListener)
                try {
                    wakeLock?.takeIf { it.isHeld }?.release()
                } catch (e: Exception) {
                    Log.e("AudioPlayer", "WakeLock release failed", e)
                }
                if (isNear) {
                    audioManager.mode = android.media.AudioManager.MODE_NORMAL
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                        audioManager.clearCommunicationDevice()
                    }
                    @Suppress("DEPRECATION")
                    audioManager.isSpeakerphoneOn = true
                    isNear = false
                }
            }
        }
    }

    val accentColor = SharkordTheme.colors.accentColor
    val cardColor = SharkordTheme.colors.cardColor
    val borderColor = SharkordTheme.colors.foregroundText.copy(alpha = 0.10f)
    val trackInactiveColor = SharkordTheme.colors.foregroundText.copy(alpha = 0.16f)
    val subtitleColor = SharkordTheme.colors.primaryText.copy(alpha = 0.6f)
    val errorColor = Color(0xFFED4245)

    val displayedProgress = when {
        isSeeking -> seekFraction
        duration > 0L -> (currentPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        else -> 0f
    }

    Row(
        modifier = modifier
            .fillMaxWidth(0.92f)
            .clip(RoundedCornerShape(12.dp))
            .background(cardColor)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (hasError) errorColor.copy(alpha = 0.2f) else accentColor)
                .clickable { playPauseAction() },
            contentAlignment = Alignment.Center
        ) {
            when {
                isBuffering -> CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp)
                )
                hasError -> Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Retry",
                    tint = errorColor,
                    modifier = Modifier.size(20.dp)
                )
                else -> Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (hasError) "Playback failed · tap to retry" else displayLabel,
                    color = if (hasError) errorColor else SharkordTheme.colors.primaryText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                val timeText = when {
                    duration > 0L && (isPlaying || currentPosition > 0L || isSeeking) -> {
                        val shownMs = if (isSeeking) (seekFraction * duration).toLong() else currentPosition
                        "${formatTime(shownMs)} / ${formatTime(duration)}"
                    }
                    duration > 0L -> formatTime(duration)
                    else -> "0:00"
                }
                Text(
                    text = timeText,
                    color = subtitleColor,
                    fontSize = 11.sp
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            val canSeek = isPrepared && duration > 0L && exoPlayer != null
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(20.dp)
                    .pointerInput(canSeek, duration) {
                        if (!canSeek) return@pointerInput
                        detectTapGestures { offset ->
                            val ratio = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val newPos = (ratio * duration).toLong()
                            exoPlayer?.seekTo(newPos)
                            currentPosition = newPos
                        }
                    }
                    .pointerInput(canSeek, duration) {
                        if (!canSeek) return@pointerInput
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
                                exoPlayer?.seekTo(newPos)
                                currentPosition = newPos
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
                    val trackHeight = 4.dp.toPx()
                    val thumbRadius = if (isSeeking) 7.dp.toPx() else 5.5.dp.toPx()
                    val centerY = size.height / 2f
                    val usableWidth = (size.width - thumbRadius * 2).coerceAtLeast(0f)
                    val trackStartX = thumbRadius
                    val trackEndX = trackStartX + usableWidth
                    val activeX = trackStartX + usableWidth * displayedProgress

                    // Inactive track
                    drawRoundRect(
                        color = trackInactiveColor,
                        topLeft = Offset(trackStartX, centerY - trackHeight / 2f),
                        size = Size((trackEndX - trackStartX).coerceAtLeast(0f), trackHeight),
                        cornerRadius = CornerRadius(trackHeight / 2f, trackHeight / 2f)
                    )
                    // Active track
                    drawRoundRect(
                        color = if (hasError) errorColor.copy(alpha = 0.4f) else accentColor,
                        topLeft = Offset(trackStartX, centerY - trackHeight / 2f),
                        size = Size((activeX - trackStartX).coerceAtLeast(0f), trackHeight),
                        cornerRadius = CornerRadius(trackHeight / 2f, trackHeight / 2f)
                    )
                    // Thumb
                    if (canSeek || displayedProgress > 0f) {
                        drawCircle(
                            color = accentColor,
                            radius = thumbRadius,
                            center = Offset(activeX, centerY)
                        )
                    }
                }
            }
        }
    }
}
