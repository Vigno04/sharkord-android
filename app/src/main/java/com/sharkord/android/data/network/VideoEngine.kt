package com.sharkord.android.data.network

import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.mediasoup.droid.Producer
import org.mediasoup.droid.SendTransport
import org.webrtc.Camera1Enumerator
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraEnumerator
import org.webrtc.EglBase
import org.webrtc.PeerConnectionFactory
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoCapturer
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.ScreenCapturerAndroid

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.withLock

class VideoEngine(
    private val context: Context,
    val eglBaseContext: EglBase.Context
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    companion object {
        private const val TAG = "VideoEngine"
    }

    private val _localVideoTrackFlow = MutableStateFlow<VideoTrack?>(null)
    val localVideoTrackFlow: StateFlow<VideoTrack?> = _localVideoTrackFlow.asStateFlow()

    private val _remoteVideoTracks = MutableStateFlow<Map<String, VideoTrack>>(emptyMap())
    val remoteVideoTracks: StateFlow<Map<String, VideoTrack>> = _remoteVideoTracks.asStateFlow()

    private val _localScreenTrackFlow = MutableStateFlow<VideoTrack?>(null)
    val localScreenTrackFlow: StateFlow<VideoTrack?> = _localScreenTrackFlow.asStateFlow()

    var cameraEnabled = false
        private set

    var screenShareEnabled = false
        private set

    private var videoProducer: Producer? = null
    private var localVideoTrack: VideoTrack? = null
    private var localVideoSource: VideoSource? = null
    private var videoCapturer: VideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null

    private var screenProducer: Producer? = null
    private var screenVideoTrack: VideoTrack? = null
    private var screenVideoSource: VideoSource? = null
    private var screenCapturer: VideoCapturer? = null
    private var screenSurfaceTextureHelper: SurfaceTextureHelper? = null

    // cache settings to prevent crashes if they change mid-call
    private var cachedFrontRes = "1280x720"
    private var cachedBackRes = "1280x720"
    private var cachedFrontFps = 30
    private var cachedBackFps = 30
    private var cachedScreenRes = "1280x720"
    private var cachedScreenFps = 30
    private var cachedDefaultCamera = "Front"
    private var isSwitchingCamera = false

    // updates cached resolution and fps settings from the active session
    fun refreshSettings() {
        cachedFrontRes = SharkordClient.session.frontVideoResolution
        cachedBackRes = SharkordClient.session.backVideoResolution
        cachedFrontFps = SharkordClient.session.frontVideoFps
        cachedBackFps = SharkordClient.session.backVideoFps
        cachedScreenRes = SharkordClient.session.screenShareResolution
        cachedScreenFps = SharkordClient.session.screenShareFps
        cachedDefaultCamera = SharkordClient.session.defaultCamera
    }

    // adds a remote video track to the state flow for UI rendering
    fun addRemoteVideoTrack(remoteId: String, track: VideoTrack) {
        _remoteVideoTracks.update { map ->
            map.toMutableMap().also { it[remoteId] = track }
        }
    }

    // removes a remote video track from the state flow
    fun removeRemoteVideoTrack(remoteId: String) {
        _remoteVideoTracks.update { map ->
            map.toMutableMap().also { it.remove(remoteId) }
        }
    }

    // clears all remote video tracks from the state flow
    fun clearRemoteVideoTracks() {
        _remoteVideoTracks.value = emptyMap()
    }

    private val cameraMutex = kotlinx.coroutines.sync.Mutex()

    // toggles local camera capture and starts or stops video production
    fun setCameraEnabled(
        activeContext: Context,
        enabled: Boolean,
        factory: PeerConnectionFactory?,
        sendTransport: SendTransport?
    ) {
        if (cameraEnabled == enabled) return
        cameraEnabled = enabled

        scope.launch {
            cameraMutex.withLock {
                if (cameraEnabled && localVideoTrack == null) {
                    startLocalVideo(activeContext, factory, sendTransport)
                } else if (!cameraEnabled && localVideoTrack != null) {
                    stopLocalVideoSuspend()
                }
            }
        }
    }

    private fun startLocalVideo(activeContext: Context, factory: PeerConnectionFactory?, sendTransport: SendTransport?) {
        if (factory == null || sendTransport == null) return
        if (localVideoTrack != null) return

        val enumerator: CameraEnumerator = if (Camera2Enumerator.isSupported(context)) {
            Camera2Enumerator(context)
        } else {
            Camera1Enumerator(true)
        }

        val deviceNames = enumerator.deviceNames
        var selectedDeviceName: String? = null
        for (deviceName in deviceNames) {
            if (enumerator.isFrontFacing(deviceName)) {
                selectedDeviceName = deviceName
                break
            }
        }
        if (selectedDeviceName == null) {
            for (deviceName in deviceNames) {
                if (!enumerator.isFrontFacing(deviceName)) {
                    selectedDeviceName = deviceName
                    break
                }
            }
        }

        if (selectedDeviceName == null) {
            Log.e(TAG, "No camera found")
            cameraEnabled = false
            return
        }

        videoCapturer = enumerator.createCapturer(selectedDeviceName, null)
        if (videoCapturer == null) {
            Log.e(TAG, "Failed to create video capturer")
            cameraEnabled = false
            return
        }

        surfaceTextureHelper = SurfaceTextureHelper.create("CaptureThread", eglBaseContext)
        localVideoSource = factory.createVideoSource(videoCapturer!!.isScreencast)
        videoCapturer?.initialize(surfaceTextureHelper, activeContext, localVideoSource?.capturerObserver)
        
        val isFront = enumerator.isFrontFacing(selectedDeviceName)
        val resParts = if (isFront) {
            cachedFrontRes.split("x")
        } else {
            cachedBackRes.split("x")
        }
        val targetWidth = resParts.getOrNull(0)?.toIntOrNull() ?: 1280
        val targetHeight = resParts.getOrNull(1)?.toIntOrNull() ?: 720
        val targetFps = if (isFront) cachedFrontFps else cachedBackFps

        var finalWidth = targetWidth
        var finalHeight = targetHeight
        var finalFps = targetFps

        try {
            val formats = enumerator.getSupportedFormats(selectedDeviceName)
            if (!formats.isNullOrEmpty()) {
                var bestFormat = formats[0]
                var minDiff = Long.MAX_VALUE
                var bestFpsDiff = Int.MAX_VALUE
                val targetPixels = targetWidth.toLong() * targetHeight.toLong()
                
                for (format in formats) {
                    val pixels = format.width.toLong() * format.height.toLong()
                    val diff = Math.abs(pixels - targetPixels)
                    val formatMaxFps = format.framerate.max / 1000
                    val fpsDiff = Math.abs(formatMaxFps - finalFps)
                    
                    if (diff < minDiff) {
                        minDiff = diff
                        bestFpsDiff = fpsDiff
                        bestFormat = format
                    } else if (diff == minDiff && fpsDiff < bestFpsDiff) {
                        bestFpsDiff = fpsDiff
                        bestFormat = format
                    }
                }
                finalWidth = bestFormat.width
                finalHeight = bestFormat.height
                val maxSupportedFps = bestFormat.framerate.max / 1000
                if (finalFps > maxSupportedFps) {
                    finalFps = maxSupportedFps
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error finding supported formats", e)
        }

        videoCapturer?.startCapture(finalWidth, finalHeight, finalFps)
        
        localVideoSource?.adaptOutputFormat(finalWidth, finalHeight, finalFps)

        localVideoTrack = factory.createVideoTrack("ARDAMSv0", localVideoSource)
        localVideoTrack?.setEnabled(true)
        _localVideoTrackFlow.value = localVideoTrack

        val producerListener = object : Producer.Listener {
            override fun onTransportClose(producer: Producer) {
                Log.d(TAG, "Video producer transport closed")
            }
        }

        try {
            val encodings = listOf(
                org.webrtc.RtpParameters.Encoding("r0", true, 1.0).apply {
                    maxFramerate = finalFps
                    maxBitrateBps = 100_000_000 // 100 Mbps (effectively unlimited, controlled by BWE)
                }
            )

            videoProducer = sendTransport.produce(
                producerListener,
                localVideoTrack,
                encodings,
                null,
                null,
                """{"kind":"video"}"""
            )
            Log.d(TAG, "Video producer created: ${videoProducer?.id}")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to produce local video", e)
        }
    }

    // stops the local video capturer and closes the video producer
    fun stopLocalVideo() {
        cameraEnabled = false
        scope.launch {
            cameraMutex.withLock {
                stopLocalVideoSuspend()
            }
        }
    }

    // disposes all video engine resources and stops all captures
    suspend fun dispose() {
        cameraEnabled = false
        screenShareEnabled = false
        cameraMutex.withLock {
            stopLocalVideoSuspend()
            stopLocalScreenShareSuspend()
        }
    }

    // switches between front and back facing cameras during an active capture
    fun switchCamera(
        activeContext: Context,
        factory: PeerConnectionFactory?,
        sendTransport: SendTransport?
    ) {
        scope.launch {
            cameraMutex.withLock {
                if (!cameraEnabled || localVideoTrack == null || videoCapturer !is org.webrtc.CameraVideoCapturer || isSwitchingCamera) return@withLock
                isSwitchingCamera = true
                val current = cachedDefaultCamera
                cachedDefaultCamera = if (current == "Front") "Back" else "Front"
                SharkordClient.session.defaultCamera = cachedDefaultCamera
                
                val isFront = cachedDefaultCamera == "Front"
                val resParts = if (isFront) {
                    cachedFrontRes.split("x")
                } else {
                    cachedBackRes.split("x")
                }
                val targetWidth = resParts.getOrNull(0)?.toIntOrNull() ?: 1280
                val targetHeight = resParts.getOrNull(1)?.toIntOrNull() ?: 720
                val targetFps = if (isFront) cachedFrontFps else cachedBackFps

                (videoCapturer as org.webrtc.CameraVideoCapturer).switchCamera(object : org.webrtc.CameraVideoCapturer.CameraSwitchHandler {
                    override fun onCameraSwitchDone(isFrontFacing: Boolean) {
                        isSwitchingCamera = false
                        videoCapturer?.changeCaptureFormat(targetWidth, targetHeight, targetFps)
                    }
                    override fun onCameraSwitchError(errorDescription: String?) {
                        isSwitchingCamera = false
                        Log.e(TAG, "Camera switch error: $errorDescription")
                    }
                })
            }
        }
    }

    private suspend fun stopLocalVideoSuspend() {
        val oldProducer = videoProducer
        val oldLocalVideoTrack = localVideoTrack
        val oldVideoCapturer = videoCapturer
        val oldLocalVideoSource = localVideoSource
        val oldSurfaceTextureHelper = surfaceTextureHelper

        videoProducer = null
        _localVideoTrackFlow.value = null
        localVideoTrack = null
        videoCapturer = null
        localVideoSource = null
        surfaceTextureHelper = null
        isSwitchingCamera = false

        if (oldVideoCapturer == null) return

        delay(500)
        
        oldProducer?.let {
            if (!it.isClosed) it.close()
        }

        oldLocalVideoTrack?.dispose()

        try {
            oldVideoCapturer.stopCapture()
        } catch (e: InterruptedException) {
            Log.e(TAG, "Failed to stop capture", e)
        } catch (e: Exception) {
            Log.e(TAG, "Exception stopping capture", e)
        }
        oldVideoCapturer.dispose()

        oldLocalVideoSource?.dispose()
        oldSurfaceTextureHelper?.dispose()
    }

    // toggles local screen sharing capture and production
    fun setScreenShareEnabled(
        activeContext: Context,
        enabled: Boolean,
        intent: Intent?,
        factory: PeerConnectionFactory?,
        sendTransport: SendTransport?
    ) {
        if (screenShareEnabled == enabled) return
        screenShareEnabled = enabled

        scope.launch {
            cameraMutex.withLock {
                if (screenShareEnabled && screenVideoTrack == null && intent != null) {
                    startLocalScreenShare(activeContext, intent, factory, sendTransport)
                } else if (!screenShareEnabled && screenVideoTrack != null) {
                    stopLocalScreenShareSuspend()
                }
            }
        }
    }

    private fun startLocalScreenShare(activeContext: Context, intent: Intent, factory: PeerConnectionFactory?, sendTransport: SendTransport?) {
        if (factory == null || sendTransport == null) return
        if (screenVideoTrack != null) return

        screenCapturer = ScreenCapturerAndroid(intent, object : android.media.projection.MediaProjection.Callback() {
            override fun onStop() {
                Log.d(TAG, "Screen sharing stopped")
                screenShareEnabled = false
                scope.launch {
                    cameraMutex.withLock { stopLocalScreenShareSuspend() }
                }
            }
        })
        
        screenSurfaceTextureHelper = SurfaceTextureHelper.create("ScreenCaptureThread", eglBaseContext)
        screenVideoSource = factory.createVideoSource(false)
        screenCapturer?.initialize(screenSurfaceTextureHelper, activeContext, screenVideoSource?.capturerObserver)
        
        val displayMetrics = activeContext.resources.displayMetrics
        val resString = cachedScreenRes
        val resParts = resString.split("x")
        val targetWidth = resParts.getOrNull(0)?.toIntOrNull() ?: 1280
        val targetHeight = resParts.getOrNull(1)?.toIntOrNull() ?: 720
        val fps = cachedScreenFps
        screenCapturer?.startCapture(targetWidth, targetHeight, fps)

        screenVideoTrack = factory.createVideoTrack("ARDAMSv0_screen", screenVideoSource)
        screenVideoTrack?.setEnabled(true)
        _localScreenTrackFlow.value = screenVideoTrack

        val producerListener = object : Producer.Listener {
            override fun onTransportClose(producer: Producer) {
                Log.d(TAG, "Screen producer transport closed")
            }
        }

        try {
            val encodings = listOf(
                org.webrtc.RtpParameters.Encoding("r0", true, 1.0).apply {
                    maxFramerate = fps
                    maxBitrateBps = 100_000_000 // 100 Mbps (effectively unlimited, controlled by BWE)
                }
            )

            val degradationPref = SharkordClient.session.screenDegradationPreference
            val appDataJson = if (degradationPref != "auto") {
                """{"kind":"screen","degradationPreference":"$degradationPref"}"""
            } else {
                """{"kind":"screen"}"""
            }

            screenProducer = sendTransport.produce(
                producerListener,
                screenVideoTrack,
                encodings,
                null,
                null,
                appDataJson
            )
            applyScreenDegradationPreference(screenProducer, degradationPref)
            Log.d(TAG, "Screen producer created: ${screenProducer?.id} (degradation=$degradationPref)")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to produce local screen", e)
        }
    }

    private suspend fun stopLocalScreenShareSuspend() {
        val oldProducer = screenProducer
        val oldTrack = screenVideoTrack
        val oldCapturer = screenCapturer
        val oldSource = screenVideoSource
        val oldSurface = screenSurfaceTextureHelper

        screenProducer = null
        _localScreenTrackFlow.value = null
        screenVideoTrack = null
        screenCapturer = null
        screenVideoSource = null
        screenSurfaceTextureHelper = null

        if (oldCapturer == null) return

        delay(500)
        
        oldProducer?.let {
            if (!it.isClosed) it.close()
        }

        oldTrack?.dispose()

        try {
            oldCapturer.stopCapture()
        } catch (e: InterruptedException) {
            Log.e(TAG, "Failed to stop screen capture", e)
        } catch (e: Exception) {
            Log.e(TAG, "Exception stopping screen capture", e)
        }
        oldCapturer.dispose()

        oldSource?.dispose()
        oldSurface?.dispose()
    }

    private fun applyScreenDegradationPreference(producer: Producer?, preference: String) {
        if (producer == null || preference == "auto") return
        try {
            val rtpSenderMethod = producer.javaClass.methods.firstOrNull { it.name == "getRtpSender" && it.parameterCount == 0 }
                ?: return
            val sender = rtpSenderMethod.invoke(producer) as? org.webrtc.RtpSender ?: return
            val params = sender.parameters ?: return
            params.degradationPreference = when (preference) {
                "balanced" -> org.webrtc.RtpParameters.DegradationPreference.BALANCED
                "maintain-framerate" -> org.webrtc.RtpParameters.DegradationPreference.MAINTAIN_FRAMERATE
                "maintain-resolution" -> org.webrtc.RtpParameters.DegradationPreference.MAINTAIN_RESOLUTION
                else -> return
            }
            sender.parameters = params
        } catch (e: Exception) {
            Log.w(TAG, "Screen degradation preference ($preference) not applied: ${e.message}")
        }
    }

}
