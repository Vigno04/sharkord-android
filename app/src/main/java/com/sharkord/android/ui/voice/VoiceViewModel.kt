package com.sharkord.android.ui.voice

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.JsonObject
import com.sharkord.android.data.network.SharkordClient
import com.sharkord.android.data.network.ServerEvent
import com.sharkord.android.data.network.ServerEventHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.webrtc.VideoTrack

data class VoiceUiState(
    val activeVoiceChannelId: Int? = null,
    val isConnectingToVoice: Boolean = false,
    val activeSpeakers: Set<String> = emptySet(),
    val activeReactions: Map<Int, List<com.sharkord.android.ui.home.components.VoiceReaction>> = emptyMap(),
    val cameraEnabled: Boolean = false,
    val isScreenSharing: Boolean = false,
    val localVideoTrack: VideoTrack? = null,
    val localScreenTrack: VideoTrack? = null,
    val remoteVideoTracks: Map<String, VideoTrack> = emptyMap(),
    val prominentVideoTrackId: String? = null,
    val prominentVideoTrack: VideoTrack? = null,
    // always available since EglBase is created at VoiceEngine init time
    val eglBaseContext: org.webrtc.EglBase.Context = SharkordClient.voiceEngine.eglBaseContext
)

class VoiceViewModel : ViewModel() {

    companion object {
        private const val TAG = "VoiceViewModel"
    }

    private val _uiState = MutableStateFlow(VoiceUiState())
    val uiState: StateFlow<VoiceUiState> = _uiState.asStateFlow()

    private var audioLevelsJob: Job? = null
    private var localVideoJob: Job? = null
    private var localScreenJob: Job? = null
    private var remoteVideoJob: Job? = null
    private var prominentTrackJob: Job? = null
    private var eventJob: Job? = null

    private var preDeafenMicMuted: Boolean = false
    private var nextReactionId: Long = 0L
    private val recentSentReactions = mutableListOf<Pair<String, Long>>()

    fun triggerReaction(userId: Int, emoji: String) {
        val id = ++nextReactionId
        val reaction = com.sharkord.android.ui.home.components.VoiceReaction(id, emoji)
        _uiState.update { current ->
            val list = (current.activeReactions[userId] ?: emptyList()) + reaction
            val trimmed = if (list.size > 5) list.takeLast(5) else list
            current.copy(activeReactions = current.activeReactions + (userId to trimmed))
        }
        viewModelScope.launch {
            delay(2600)
            _uiState.update { current ->
                val list = current.activeReactions[userId] ?: emptyList()
                val remaining = list.filter { it.id != id }
                if (remaining.isEmpty()) {
                    current.copy(activeReactions = current.activeReactions - userId)
                } else {
                    current.copy(activeReactions = current.activeReactions + (userId to remaining))
                }
            }
        }
    }

    init {
        viewModelScope.launch {
            SharkordClient.voiceEngine.connectionState.collect { state ->
                val isDisconnected = state == com.sharkord.android.data.network.VoiceConnectionState.DISCONNECTED ||
                        state == com.sharkord.android.data.network.VoiceConnectionState.FAILED
                if (isDisconnected && (_uiState.value.activeVoiceChannelId != null || _uiState.value.isConnectingToVoice)) {
                    // voiceEngine disconnected/failed but UI is still active
                    _uiState.update { 
                        it.copy(
                            activeVoiceChannelId = null, 
                            isConnectingToVoice = false,
                            activeSpeakers = emptySet(), 
                            activeReactions = emptyMap(),
                            cameraEnabled = false, 
                            isScreenSharing = false,
                            localVideoTrack = null, 
                            localScreenTrack = null,
                            remoteVideoTracks = emptyMap(),
                            prominentVideoTrackId = null,
                            prominentVideoTrack = null
                        ) 
                    }
                    audioLevelsJob?.cancel()
                    localVideoJob?.cancel()
                    remoteVideoJob?.cancel()
                    prominentTrackJob?.cancel()
                }
            }
        }

        prominentTrackJob = viewModelScope.launch {
            var currentProminentUserId: String? = null
            var lastSpeakerSwitchTime = 0L
            var lastCurrentSpeakerActiveTime = 0L
            val SWITCH_DELAY_MS = 2000L    // minimum time to show current speaker before switching
            val SILENCE_GRACE_MS = 2000L   // how long to keep current speaker after they go silent

            kotlinx.coroutines.flow.combine(
                SharkordClient.voiceEngine.audioLevels,
                SharkordClient.voiceEngine.videoEngine.remoteVideoTracks
            ) { levels, tracks ->
                val speakers = levels.filter { it.value > 0.02f }.keys.filter { it != "local" }
                Pair(speakers, tracks)
            }.collect { (speakers, tracks) ->
                if (tracks.isEmpty()) {
                    if (_uiState.value.prominentVideoTrackId != null) {
                        _uiState.update { it.copy(prominentVideoTrackId = null, prominentVideoTrack = null) }
                    }
                    currentProminentUserId = null
                    return@collect
                }

                val now = System.currentTimeMillis()

                // Track when the current prominent user was last speaking
                if (currentProminentUserId != null && speakers.contains(currentProminentUserId)) {
                    lastCurrentSpeakerActiveTime = now
                }

                var newProminentUserId = currentProminentUserId

                if (speakers.isNotEmpty()) {
                    // Only switch away from the current speaker if they have been silent for the grace period
                    val currentSpeakerSilentFor = now - lastCurrentSpeakerActiveTime
                    val canSwitch = currentProminentUserId == null
                        || !speakers.contains(currentProminentUserId) && currentSpeakerSilentFor >= SILENCE_GRACE_MS
                        || now - lastSpeakerSwitchTime >= SWITCH_DELAY_MS

                    if (canSwitch) {
                        // Pick the loudest speaker that has a video track (not the current one unless they are still speaking)
                        val speakingUserWithVideo = speakers
                            .filter { speakerId -> tracks.keys.any { it.startsWith("$speakerId:") } }
                            .firstOrNull { it != currentProminentUserId }
                            ?: speakers.firstOrNull { speakerId -> tracks.keys.any { it.startsWith("$speakerId:") } }

                        if (speakingUserWithVideo != null && speakingUserWithVideo != currentProminentUserId) {
                            newProminentUserId = speakingUserWithVideo
                            lastSpeakerSwitchTime = now
                            lastCurrentSpeakerActiveTime = now
                        }
                    }
                }

                // If we have no prominent user at all, pick someone with video (initialization only)
                if (newProminentUserId == null || !tracks.keys.any { it.startsWith("$newProminentUserId:") }) {
                    val firstTrackKey = tracks.keys.firstOrNull()
                    newProminentUserId = firstTrackKey?.substringBefore(":")
                    lastSpeakerSwitchTime = now
                    lastCurrentSpeakerActiveTime = now
                }
                // NOTE: if newProminentUserId is non-null and their track still exists but they stopped talking,
                // we intentionally keep them — don't fall back to firstOrNull here

                currentProminentUserId = newProminentUserId

                // Now select the specific track for the prominent user (prefer camera over screen)
                var newProminentTrackId: String? = null
                var newProminentTrack: VideoTrack? = null

                if (currentProminentUserId != null) {
                    val userCameraKey = "$currentProminentUserId:video"
                    val userScreenKey = "$currentProminentUserId:screen"
                    val externalVideoKey = "$currentProminentUserId:external_video"

                    when {
                        tracks.containsKey(userCameraKey) -> {
                            newProminentTrackId = userCameraKey
                            newProminentTrack = tracks[userCameraKey]
                        }
                        tracks.containsKey(userScreenKey) -> {
                            newProminentTrackId = userScreenKey
                            newProminentTrack = tracks[userScreenKey]
                        }
                        tracks.containsKey(externalVideoKey) -> {
                            newProminentTrackId = externalVideoKey
                            newProminentTrack = tracks[externalVideoKey]
                        }
                        else -> {
                            newProminentTrackId = tracks.keys.firstOrNull { it.startsWith("$currentProminentUserId:") }
                            newProminentTrack = newProminentTrackId?.let { tracks[it] }
                        }
                    }
                }

                if (_uiState.value.prominentVideoTrackId != newProminentTrackId || _uiState.value.prominentVideoTrack != newProminentTrack) {
                    _uiState.update { it.copy(prominentVideoTrackId = newProminentTrackId, prominentVideoTrack = newProminentTrack) }
                }
            }
        }

        // observe server events to handle voice side effects (WebRTC consumers)
        eventJob = viewModelScope.launch {
            SharkordClient.webSocket.incomingEvents.collect { event ->
                val parsed = ServerEventHandler.parse(event) ?: return@collect
                val activeChannelId = _uiState.value.activeVoiceChannelId

                when (parsed) {
                    is ServerEvent.UserLeftVoice -> {
                        if (parsed.channelId == activeChannelId) {
                            SharkordClient.voiceEngine.clearRemoteProducersForUser(parsed.userId)
                            _uiState.update { it.copy(activeReactions = it.activeReactions - parsed.userId) }
                        }
                    }
                    is ServerEvent.VoiceProducerClosed -> {
                        if (parsed.channelId == activeChannelId) {
                            SharkordClient.voiceEngine.removeRemoteProducer(parsed.remoteId, parsed.kind)
                        }
                    }
                    is ServerEvent.VoiceNewProducer -> {
                        if (parsed.channelId == activeChannelId && parsed.remoteId != SharkordClient.currentUserId) {
                            SharkordClient.voiceEngine.consumeRemoteProducer(parsed.remoteId, parsed.kind)
                        }
                    }
                    is ServerEvent.UserVoiceReaction -> {
                        if (parsed.channelId == activeChannelId) {
                            val now = System.currentTimeMillis()
                            recentSentReactions.removeAll { now - it.second > 4000 }
                            val isOwnRecent = parsed.userId == SharkordClient.currentUserId &&
                                recentSentReactions.any { it.first == parsed.emoji && now - it.second < 1500 }
                            if (!isOwnRecent) {
                                triggerReaction(parsed.userId, parsed.emoji)
                            }
                        }
                    }
                    is ServerEvent.UserVoiceMoved -> {
                        if (activeChannelId == parsed.fromChannelId) {
                            joinVoiceChannel(parsed.channelId, com.sharkord.android.SharkordApplication.instance, "")
                        }
                    }
                    else -> {}
                }
            }
        }
    }

    // used for direct message calls: avoids duplicate joins and optionally enables the camera
    fun joinCallChannel(channelId: Int, context: Context, channelName: String, video: Boolean) {
        val state = _uiState.value
        if (state.activeVoiceChannelId == channelId || state.isConnectingToVoice) return
        joinVoiceChannel(channelId, context, channelName, autoEnableCamera = video)
    }

    fun joinVoiceChannel(
        channelId: Int,
        context: Context,
        channelName: String,
        autoEnableCamera: Boolean = false
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isConnectingToVoice = true) }
            try {
                // disconnect from current voice channel first if switching
                if (_uiState.value.activeVoiceChannelId != null && _uiState.value.activeVoiceChannelId != channelId) {
                    try {
                        if (SharkordClient.voiceEngine.isConnected.value) {
                            SharkordClient.voiceEngine.leaveChannel()
                            SharkordClient.webSocket.sendMutationAwait("voice.leave", JsonObject())
                        }
                        // stop the service before starting a new connection
                        val stopIntent = android.content.Intent(context, com.sharkord.android.data.network.VoiceService::class.java).apply {
                            action = com.sharkord.android.data.network.VoiceService.ACTION_STOP
                        }
                        context.startService(stopIntent)
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to leave current voice channel before switching", e)
                    }
                }

                val input = JsonObject().apply {
                    addProperty("channelId", channelId)
                    add("state", JsonObject().apply {
                        addProperty("micMuted", false)
                        addProperty("soundMuted", false)
                    })
                }
                val routerCapabilities = SharkordClient.webSocket.sendMutationAwait("voice.join", input)
                SharkordClient.voiceEngine.joinChannel(channelId, routerCapabilities)
                SharkordClient.voiceEngine.setMicEnabled(true)
                SharkordClient.voiceEngine.setSoundEnabled(true)
                
                viewModelScope.launch {
                    delay(800) // wait for hardware audio routing to settle into MODE_IN_COMMUNICATION
                    val state = SharkordClient.voiceEngine.connectionState.value
                    if (state != com.sharkord.android.data.network.VoiceConnectionState.FAILED &&
                        state != com.sharkord.android.data.network.VoiceConnectionState.DISCONNECTED
                    ) {
                        com.sharkord.android.audio.SoundEngine.playSound(com.sharkord.android.audio.SoundType.OWN_USER_JOINED_VOICE_CHANNEL)
                        _uiState.update { 
                            it.copy(
                                activeVoiceChannelId = channelId,
                                isConnectingToVoice = false,
                                eglBaseContext = SharkordClient.voiceEngine.eglBaseContext
                            ) 
                        }
                        if (autoEnableCamera && !_uiState.value.cameraEnabled) {
                            toggleCamera(context)
                        }
                    } else {
                        _uiState.update { it.copy(isConnectingToVoice = false) }
                    }
                }
                
                audioLevelsJob?.cancel()
                audioLevelsJob = viewModelScope.launch {
                    SharkordClient.voiceEngine.audioLevels.collect { levels ->
                        val speakers = levels.filter { it.value > 0.02f || it.value > 5f }.keys
                        _uiState.update { it.copy(activeSpeakers = speakers) }
                    }
                }
                
                localVideoJob?.cancel()
                localVideoJob = viewModelScope.launch {
                    SharkordClient.voiceEngine.videoEngine.localVideoTrackFlow.collect { track ->
                        _uiState.update { it.copy(localVideoTrack = track) }
                    }
                }
                
                localScreenJob?.cancel()
                localScreenJob = viewModelScope.launch {
                    SharkordClient.voiceEngine.videoEngine.localScreenTrackFlow.collect { track ->
                        _uiState.update { it.copy(localScreenTrack = track) }
                    }
                }
                
                remoteVideoJob?.cancel()
                remoteVideoJob = viewModelScope.launch {
                    SharkordClient.voiceEngine.videoEngine.remoteVideoTracks.collect { tracks ->
                        _uiState.update { it.copy(remoteVideoTracks = tracks) }
                    }
                }
                
                // start Foreground Service
                val startIntent = android.content.Intent(context, com.sharkord.android.data.network.VoiceService::class.java).apply {
                    action = com.sharkord.android.data.network.VoiceService.ACTION_START
                    putExtra("EXTRA_CHANNEL_NAME", channelName)
                }
                androidx.core.content.ContextCompat.startForegroundService(context, startIntent)

            } catch (e: Exception) {
                Log.e(TAG, "Failed to join voice channel", e)
                _uiState.update { it.copy(isConnectingToVoice = false) }
            }
        }
    }

    fun leaveVoiceChannel(context: Context) {
        viewModelScope.launch {
            try {
                val stopIntent = android.content.Intent(context, com.sharkord.android.data.network.VoiceService::class.java).apply {
                    action = com.sharkord.android.data.network.VoiceService.ACTION_STOP
                }
                context.startService(stopIntent)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to send stop intent to voice service", e)
            }
        }
    }

    fun toggleMic(channelId: Int, currentMuted: Boolean, currentDeafened: Boolean) {
        val newMuted = !currentMuted
        val newDeafened = if (!newMuted && currentDeafened) false else currentDeafened
        
        preDeafenMicMuted = newMuted
        updateVoiceState(channelId, newMuted, newDeafened)
    }

    fun toggleDeafen(channelId: Int, currentMuted: Boolean, currentDeafened: Boolean) {
        val newDeafened = !currentDeafened
        val newMuted: Boolean

        if (newDeafened) {
            preDeafenMicMuted = currentMuted
            newMuted = true
        } else {
            newMuted = preDeafenMicMuted
        }

        updateVoiceState(channelId, newMuted, newDeafened)
    }

    private fun updateVoiceState(channelId: Int, micMuted: Boolean, soundMuted: Boolean) {
        SharkordClient.voiceEngine.setMicEnabled(!micMuted)
        SharkordClient.voiceEngine.setSoundEnabled(!soundMuted)

        // note: Optimistic UI state updates for other components (like voice user lists)
        // are handled by the ServerEvent system when the WebSocket pushes the state update back.
        // we do play the sound effect immediately:
        com.sharkord.android.audio.SoundEngine.playSound(
            if (micMuted) com.sharkord.android.audio.SoundType.OWN_USER_MUTED_MIC else com.sharkord.android.audio.SoundType.OWN_USER_UNMUTED_MIC
        )
        
        viewModelScope.launch {
            try {
                val input = JsonObject().apply {
                    addProperty("micMuted", micMuted)
                    addProperty("soundMuted", soundMuted)
                }
                SharkordClient.webSocket.sendMutationAwait("voice.updateState", input)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to update voice state", e)
            }
        }
    }

    fun switchCamera(context: Context) {
        SharkordClient.voiceEngine.switchCamera(context)
    }

    fun toggleCamera(context: Context) {
        val newState = !_uiState.value.cameraEnabled
        _uiState.update { it.copy(cameraEnabled = newState) }
        
        com.sharkord.android.audio.SoundEngine.playSound(
            if (newState) com.sharkord.android.audio.SoundType.OWN_USER_STARTED_WEBCAM else com.sharkord.android.audio.SoundType.OWN_USER_STOPPED_WEBCAM
        )
        
        SharkordClient.voiceEngine.setCameraEnabled(context, newState)
        
        val serviceIntent = android.content.Intent(context, com.sharkord.android.data.network.VoiceService::class.java).apply {
            action = com.sharkord.android.data.network.VoiceService.ACTION_UPDATE_CAMERA_STATE
        }
        androidx.core.content.ContextCompat.startForegroundService(context, serviceIntent)
        
        _uiState.value.activeVoiceChannelId?.let { channelId ->
            viewModelScope.launch {
                try {
                    if (!newState) {
                        val closeInput = JsonObject().apply {
                            addProperty("kind", "video")
                        }
                        SharkordClient.webSocket.sendMutationAwait("voice.closeProducer", closeInput)
                    }
                    val updateInput = JsonObject().apply {
                        addProperty("webcamEnabled", newState)
                    }
                    SharkordClient.webSocket.sendMutationAwait("voice.updateState", updateInput)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to update camera state", e)
                }
            }
        }
    }

    fun toggleScreenShare(context: Context, enabled: Boolean, data: android.content.Intent?) {
        _uiState.update { it.copy(isScreenSharing = enabled) }
        
        com.sharkord.android.audio.SoundEngine.playSound(
            if (enabled) com.sharkord.android.audio.SoundType.OWN_USER_STARTED_WEBCAM else com.sharkord.android.audio.SoundType.OWN_USER_STOPPED_WEBCAM
        )

        val serviceIntent = android.content.Intent(context, com.sharkord.android.data.network.VoiceService::class.java).apply {
            action = if (enabled) com.sharkord.android.data.network.VoiceService.ACTION_START_SCREEN_SHARE else com.sharkord.android.data.network.VoiceService.ACTION_STOP_SCREEN_SHARE
            if (data != null) {
                putExtra("EXTRA_MEDIA_PROJECTION_INTENT", data)
            }
        }
        androidx.core.content.ContextCompat.startForegroundService(context, serviceIntent)
        
        if (enabled && data != null) {
            _uiState.value.activeVoiceChannelId?.let { channelId ->
                viewModelScope.launch {
                    try {
                        val updateInput = JsonObject().apply {
                            addProperty("sharingScreen", true)
                        }
                        SharkordClient.webSocket.sendMutationAwait("voice.updateState", updateInput)
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to update screen share state", e)
                    }
                }
            }
        } else {
            _uiState.value.activeVoiceChannelId?.let { channelId ->
                viewModelScope.launch {
                    try {
                        val closeInput = JsonObject().apply {
                            addProperty("kind", "screen")
                        }
                        SharkordClient.webSocket.sendMutationAwait("voice.closeProducer", closeInput)
                        val updateInput = JsonObject().apply {
                            addProperty("sharingScreen", false)
                        }
                        SharkordClient.webSocket.sendMutationAwait("voice.updateState", updateInput)
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to stop screen share", e)
                    }
                }
            }
        }
    }

    fun sendVoiceReaction(emoji: String) {
        val ownUserId = SharkordClient.currentUserId
        if (ownUserId != null) {
            recentSentReactions.add(emoji to System.currentTimeMillis())
            triggerReaction(ownUserId, emoji)
        }
        viewModelScope.launch {
            try {
                val input = JsonObject().apply {
                    addProperty("emoji", emoji)
                }
                SharkordClient.webSocket.sendMutationAwait("voice.sendReaction", input)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to send voice reaction", e)
            }
        }
    }

    fun moveUser(userId: Int, targetChannelId: Int) {
        viewModelScope.launch {
            try {
                val input = JsonObject().apply {
                    addProperty("userId", userId)
                    addProperty("channelId", targetChannelId)
                }
                SharkordClient.webSocket.sendMutationAwait("voice.moveUser", input)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to move user", e)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        audioLevelsJob?.cancel()
        localVideoJob?.cancel()
        localScreenJob?.cancel()
        remoteVideoJob?.cancel()
        prominentTrackJob?.cancel()
        eventJob?.cancel()
    }
}
