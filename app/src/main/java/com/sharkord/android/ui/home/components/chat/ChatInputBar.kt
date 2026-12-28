package com.sharkord.android.ui.home.components.chat

import com.sharkord.android.ui.theme.SharkordTheme
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SentimentSatisfiedAlt
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.text.HtmlCompat
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.text.TextRange
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import com.sharkord.android.R
import com.sharkord.android.data.model.Channel
import com.sharkord.android.data.model.Emoji
import com.sharkord.android.data.model.Role
import com.sharkord.android.data.model.User
import com.sharkord.android.data.network.SharkordClient
import com.sharkord.android.ui.components.AsyncImageState
import com.sharkord.android.ui.components.rememberAsyncImagePainter
import com.sharkord.android.ui.components.rememberAsyncImageState
import com.sharkord.android.ui.home.ChatUiState
import com.sharkord.android.ui.home.components.EmojiMapper
import com.sharkord.android.utils.MessageHtmlUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Extracts an active `:shortcode` query immediately before the cursor, if present.
 * Returns `(colonIndex, query)` when `:` is at start-of-text or preceded by whitespace
 * and followed by at least 2 valid shortcode characters with no spaces or closing `:`.
 */
internal fun extractEmojiShortcodeQuery(textBeforeCursor: String): Pair<Int, String>? {
    val lastColonIndex = textBeforeCursor.lastIndexOf(':')
    if (lastColonIndex == -1) return null
    val isValidStart = lastColonIndex == 0 || textBeforeCursor[lastColonIndex - 1].isWhitespace()
    if (!isValidStart) return null
    val query = textBeforeCursor.substring(lastColonIndex + 1)
    if (query.length < 2) return null
    if (query.any { it.isWhitespace() || it == ':' || it == '/' }) return null
    return lastColonIndex to query
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ChatInputBar(
    channelName: String,
    users: List<User>,
    roles: List<Role> = emptyList(),
    channels: List<Channel> = emptyList(),
    customEmojis: List<Emoji> = emptyList(),
    uiState: ChatUiState,
    inputText: TextFieldValue,
    onInputTextChanged: (TextFieldValue) -> Unit,
    onSend: (String) -> Unit,
    onCancelReply: () -> Unit,
    onCancelEdit: () -> Unit,
    onFileUpload: (String, String) -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onSendAudioRecording: (String, ByteArray) -> Unit,
    isEmojiPickerOpen: Boolean = false,
    onToggleEmojiPicker: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cardColor = SharkordTheme.colors.cardColor
    val textPrimary = SharkordTheme.colors.primaryText
    val textSecondary = SharkordTheme.colors.primaryText.copy(alpha = 0.5f)
    val textMuted = SharkordTheme.colors.primaryText.copy(alpha = 0.5f)
    val accentColor = SharkordTheme.colors.accentColor
    val keyboardController = LocalSoftwareKeyboardController.current
    val coroutineScope = rememberCoroutineScope()

    // voice Recorder State
    var isRecording by remember { mutableStateOf(false) }
    var isHoldToRecordMode by remember { mutableStateOf(false) }
    var recordingTimer by remember { mutableIntStateOf(0) }
    var recordCancelDistance by remember { mutableFloatStateOf(0f) }
    var hasSwipeCancelled by remember { mutableStateOf(false) }
    var mediaRecorder by remember { mutableStateOf<android.media.MediaRecorder?>(null) }
    var audioFilepath by remember { mutableStateOf<String?>(null) }
    
    // attachment Menu State
    var isAttachmentMenuOpen by remember { mutableStateOf(false) }
    var showCameraCapture by remember { mutableStateOf(false) }

    val startRecording = {
        try {
            val file = java.io.File(context.cacheDir, "voice_note_${System.currentTimeMillis()}.m4a")
            audioFilepath = file.absolutePath
            recordCancelDistance = 0f
            hasSwipeCancelled = false

            val recorder = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                android.media.MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                android.media.MediaRecorder()
            }.apply {
                setAudioSource(android.media.MediaRecorder.AudioSource.MIC)
                setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC)
                setAudioChannels(1)
                setAudioSamplingRate(44100)
                setAudioEncodingBitRate(64000)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            mediaRecorder = recorder
            isRecording = true

            try {
                val vibrator = context.getSystemService(android.content.Context.VIBRATOR_SERVICE) as android.os.Vibrator
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    vibrator.vibrate(android.os.VibrationEffect.createOneShot(50, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(50)
                }
            } catch (_: Exception) {}
        } catch (e: Exception) {
            Log.e("ChatInputBar", "Failed to start audio recording", e)
        }
    }

    val stopAndSendRecording = {
        try {
            mediaRecorder?.apply {
                stop()
                release()
            }
            mediaRecorder = null
            isRecording = false

            if (!hasSwipeCancelled && audioFilepath != null) {
                val file = java.io.File(audioFilepath!!)
                if (recordingTimer < 1) {
                    if (file.exists()) file.delete()
                    android.widget.Toast.makeText(context, context.getString(R.string.chat_voiceMessageTooShort), android.widget.Toast.LENGTH_SHORT).show()
                } else if (file.exists() && file.length() > 0) {
                    val fileBytes = file.readBytes()
                    onSendAudioRecording(file.name, fileBytes)
                }
            }
        } catch (e: Exception) {
            Log.e("ChatInputBar", "Failed to stop recording", e)
            mediaRecorder = null
            isRecording = false
        }
    }

    val cancelRecording = {
        try {
            mediaRecorder?.apply {
                stop()
                release()
            }
        } catch (_: Exception) {}
        mediaRecorder = null
        isRecording = false
        hasSwipeCancelled = true
        recordCancelDistance = 0f
        audioFilepath?.let { java.io.File(it).delete() }
    }

    LaunchedEffect(isRecording) {
        if (isRecording) {
            recordingTimer = 0
            while (isRecording) {
                delay(1000)
                recordingTimer++
                if (recordingTimer >= 1800) {
                    stopAndSendRecording()
                }
            }
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (!isGranted) {
            android.widget.Toast.makeText(context, context.getString(R.string.chat_microphonePermissionRequired), android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    // file Picker
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            val contentResolver = context.contentResolver
            // get original filename
            var originalName = "file.bin"
            if (uri.scheme == "content") {
                val cursor = context.contentResolver.query(uri, null, null, null, null)
                cursor?.use {
                    if (it.moveToFirst()) {
                        val index = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (index != -1) {
                            originalName = it.getString(index)
                        }
                    }
                }
            }
            if (originalName == "file.bin") {
                originalName = uri.path?.substringAfterLast('/') ?: "file.bin"
            }

            try {
                onFileUpload(originalName, uri.toString())
            } catch (e: Exception) {
                Log.e("ChatInputBar", "Failed to process file uri", e)
            }
        }
    }

    // gallery Picker
    val galleryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            var originalName = "gallery_media"
            if (uri.scheme == "content") {
                val cursor = context.contentResolver.query(uri, null, null, null, null)
                cursor?.use {
                    if (it.moveToFirst()) {
                        val index = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (index != -1) {
                            originalName = it.getString(index) ?: "gallery_media"
                        }
                    }
                }
            }
            if (originalName == "gallery_media") {
                originalName = uri.path?.substringAfterLast('/') ?: "gallery_media"
            }
            if (!originalName.contains(".")) {
                val mimeType = context.contentResolver.getType(uri)
                val extension = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
                if (extension != null) {
                    originalName = "$originalName.$extension"
                }
            }
            try {
                onFileUpload(originalName, uri.toString())
            } catch (e: Exception) {
                Log.e("ChatInputBar", "Failed to process gallery uri", e)
            }
        }
    }

    val focusRequester = remember { FocusRequester() }

    val cursorIndex = inputText.selection.start.coerceIn(0, inputText.text.length)
    val textBeforeCursor = inputText.text.substring(0, cursorIndex)
    val lastAtSymbolIndex = textBeforeCursor.lastIndexOf('@')
    val lastHashSymbolIndex = textBeforeCursor.lastIndexOf('#')
    val lastSpaceIndex = textBeforeCursor.lastIndexOf(' ')
    val isValidMentionStart = lastAtSymbolIndex == 0 || (lastAtSymbolIndex > 0 && textBeforeCursor[lastAtSymbolIndex - 1].isWhitespace())
    val mentionQuery = if (lastAtSymbolIndex != -1 && isValidMentionStart && lastAtSymbolIndex >= lastSpaceIndex) {
        textBeforeCursor.substring(lastAtSymbolIndex + 1)
    } else null

    val isValidChannelStart = lastHashSymbolIndex == 0 || (lastHashSymbolIndex > 0 && textBeforeCursor[lastHashSymbolIndex - 1].isWhitespace())
    val channelQuery = if (lastHashSymbolIndex != -1 && isValidChannelStart && lastHashSymbolIndex >= lastSpaceIndex) {
        textBeforeCursor.substring(lastHashSymbolIndex + 1)
    } else null

    val emojiShortcodeMatch = remember(textBeforeCursor) {
        extractEmojiShortcodeQuery(textBeforeCursor)
    }
    val emojiColonIndex = emojiShortcodeMatch?.first ?: -1
    val emojiQuery = emojiShortcodeMatch?.second

    val filteredUsers = remember(mentionQuery, users) {
        if (mentionQuery != null) {
            users.filter { it.name.contains(mentionQuery, ignoreCase = true) }.take(8)
        } else emptyList()
    }

    val filteredRoles = remember(mentionQuery, roles) {
        if (mentionQuery != null) {
            roles.filter { it.name.contains(mentionQuery, ignoreCase = true) }.take(5)
        } else emptyList()
    }

    val filteredChannels = remember(channelQuery, channels) {
        if (channelQuery != null) {
            channels.filter { !it.isDm && it.name.contains(channelQuery, ignoreCase = true) }.take(8)
        } else emptyList()
    }

    val filteredCustomEmojis = remember(emojiQuery, customEmojis) {
        if (emojiQuery != null && customEmojis.isNotEmpty()) {
            val prefixMatches = customEmojis.filter { it.name.startsWith(emojiQuery, ignoreCase = true) }
            val containsMatches = customEmojis.filter {
                !it.name.startsWith(emojiQuery, ignoreCase = true) && it.name.contains(emojiQuery, ignoreCase = true)
            }
            (prefixMatches + containsMatches).take(8)
        } else emptyList()
    }

    val filteredStandardEmojis = remember(emojiQuery) {
        if (emojiQuery != null) {
            EmojiMapper.search(emojiQuery, limit = 10)
        } else emptyList()
    }

    val processMentionsAndSend: (String) -> Unit = { rawText ->
        // Escape plain text before adding our own HTML markup. Otherwise the server
        // treats typed '<...>' sequences as tags and drops them.
        var processedText = MessageHtmlUtils.markdownToHtml(MessageHtmlUtils.escapeHtml(rawText))
        // Replace role mentions, user mentions, and channel references only outside code blocks and links.
        processedText = MessageHtmlUtils.transformOutsideCodeAndLinks(processedText) { segment ->
            var updated = segment
            // Replace role mentions first
            val sortedRoles = roles.sortedByDescending { it.name.length }
            sortedRoles.forEach { role ->
                val escapedRoleName = MessageHtmlUtils.escapeHtml(role.name)
                val roleRegex = Regex("(?<=^|\\s)@${Regex.escape(escapedRoleName)}(?=\\s|$|\\p{Punct})", RegexOption.IGNORE_CASE)
                updated = updated.replace(roleRegex) { matchResult ->
                    """<span data-type="role-mention" class="role-mention" data-role-id="${role.id}">${matchResult.value}</span>"""
                }
            }
            // Replace user mentions
            val sortedUsers = users.sortedByDescending { it.name.length }
            sortedUsers.forEach { user ->
                val escapedUserName = MessageHtmlUtils.escapeHtml(user.name)
                val mentionRegex = Regex("(?<=^|\\s)@${Regex.escape(escapedUserName)}(?=\\s|$|\\p{Punct})", RegexOption.IGNORE_CASE)
                updated = updated.replace(mentionRegex) { matchResult ->
                    """<span data-type="mention" class="mention" data-user-id="${user.id}">${matchResult.value}</span>"""
                }
            }
            // Replace channel references
            val sortedChannels = channels.filter { !it.isDm }.sortedByDescending { it.name.length }
            sortedChannels.forEach { channel ->
                val escapedChannelName = MessageHtmlUtils.escapeHtml(channel.name)
                val channelRegex = Regex("(?<=^|\\s)#${Regex.escape(escapedChannelName)}(?=\\s|$|\\p{Punct})", RegexOption.IGNORE_CASE)
                updated = updated.replace(channelRegex) { matchResult ->
                    """<span data-type="channel-reference" class="channel-reference" data-channel-id="${channel.id}">${matchResult.value}</span>"""
                }
            }
            updated
        }
        onSend(processedText)
    }

    val hasText = inputText.text.isNotBlank()

    val baseModifier = modifier.fillMaxWidth()
    val finalModifier = if (isEmojiPickerOpen) {
        baseModifier
    } else {
        baseModifier.navigationBarsPadding()
    }

    Column(
        modifier = finalModifier
            .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp)
    ) {
        // typing Indicator
        val typingUserIds = uiState.typingUsers
        if (typingUserIds.isNotEmpty()) {
            val typingNames = typingUserIds.map { id -> users.find { it.id == id }?.name ?: stringResource(id = R.string.chat_someoneTyping) }
            val typingText = when {
                typingNames.size == 1 -> stringResource(id = R.string.chat_userIsTyping, typingNames[0])
                typingNames.size == 2 -> stringResource(id = R.string.chat_usersAreTyping, typingNames[0], typingNames[1])
                else -> stringResource(id = R.string.chat_severalPeopleAreTyping)
            }
            Row(
                modifier = Modifier.padding(start = 16.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = typingText,
                    color = textSecondary,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.width(4.dp))
                TypingDotsWave()
            }
        }

        // attachments
        if (uiState.attachedFiles.isNotEmpty() || uiState.isUploadingAttachment) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                uiState.attachedFiles.forEach { file ->
                    Row(
                        modifier = Modifier
                            .background(cardColor, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        when {
                            file.isImage && file.localUri != null -> {
                                val imgState = rememberAsyncImageState(file.localUri)
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(SharkordTheme.colors.cardColor),
                                    contentAlignment = Alignment.Center
                                ) {
                                    when (imgState) {
                                        is AsyncImageState.Success -> Image(
                                            painter = imgState.painter,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        is AsyncImageState.Loading -> CircularProgressIndicator(
                                            color = accentColor,
                                            modifier = Modifier.size(12.dp),
                                            strokeWidth = 1.5.dp
                                        )
                                        else -> Text("🖼️", fontSize = 16.sp)
                                    }
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            file.isVideo && file.localUri != null -> {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color.Black),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AndroidView(
                                        factory = { ctx ->
                                            android.widget.VideoView(ctx).apply {
                                                setVideoURI(Uri.parse(file.localUri))
                                                setOnPreparedListener { mp -> mp.seekTo(1) }
                                            }
                                        },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        tint = SharkordTheme.colors.foregroundText.copy(alpha = 0.85f),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            else -> {
                                Text(text = "📎", fontSize = 14.sp)
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                        }

                        Text(
                            text = file.displayName,
                            color = textPrimary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 120.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Remove",
                            tint = textSecondary,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { onRemoveAttachment(file.id) }
                        )
                    }
                }
                if (uiState.isUploadingAttachment) {
                    Row(
                        modifier = Modifier
                            .background(cardColor, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (uiState.uploadProgress != null) {
                            CircularProgressIndicator(
                                progress = uiState.uploadProgress.toFloat() / 100f,
                                color = accentColor,
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            CircularProgressIndicator(
                                color = accentColor,
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(id = R.string.chat_uploading),
                            color = textSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        // reply Preview
        AnimatedVisibility(
            visible = uiState.replyTarget != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            val target = uiState.replyTarget
            if (target != null) {
                val replyAuthor = users.find { it.id == target.userId }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            color = SharkordTheme.colors.cardColor,
                            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
                        )
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val avatarUrl = com.sharkord.android.data.network.SharkordClient.getFileUrl(replyAuthor?.avatar)
                    val avatarPainter = com.sharkord.android.ui.components.rememberAsyncImagePainter(avatarUrl, fallbackResourceId = null)
                    
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(SharkordTheme.colors.bgColor),
                        contentAlignment = Alignment.Center
                    ) {
                        if (avatarPainter != null) {
                            Image(
                                painter = avatarPainter,
                                contentDescription = "User Avatar",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text(
                                text = replyAuthor?.name?.take(1)?.uppercase() ?: "?",
                                color = SharkordTheme.colors.foregroundText,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                    }
                    
                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(id = R.string.common_replyingTo, replyAuthor?.name ?: "Unknown"),
                            color = textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        val snippet = remember(target.content, target.files) {
                            var text = MessageHtmlUtils.toPlainPreview(target.content)
                            if (text.isEmpty() && target.files.isNotEmpty()) {
                                val file = target.files.first()
                                text = when {
                                    file.isVideo -> "Video"
                                    file.isImage -> "Photo"
                                    file.mimeType?.startsWith("audio/") == true -> "Audio"
                                    else -> "File"
                                }
                            }
                            text
                        }
                        Text(
                            text = snippet,
                            color = textSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onCancelReply,
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Cancel Reply",
                            tint = textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // edit Preview
        AnimatedVisibility(
            visible = uiState.editingMessage != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            val target = uiState.editingMessage
            if (target != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            color = SharkordTheme.colors.cardColor,
                            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
                        )
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(id = R.string.common_editMessage),
                            color = accentColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        val snippet = remember(target.content) {
                            MessageHtmlUtils.toPlainPreview(target.content)
                        }
                        Text(
                            text = snippet,
                            color = textSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onCancelEdit,
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Cancel Edit",
                            tint = textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // Attachment Menu
        AnimatedVisibility(
            visible = isAttachmentMenuOpen,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            AttachmentMenu(
                onCameraClick = {
                    isAttachmentMenuOpen = false
                    showCameraCapture = true
                },
                onGalleryClick = {
                    isAttachmentMenuOpen = false
                    galleryPickerLauncher.launch(
                        androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                    )
                },
                onFilesClick = {
                    isAttachmentMenuOpen = false
                    filePickerLauncher.launch("*/*")
                },
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }

        // Mention List (@users and @roles)
        AnimatedVisibility(
            visible = filteredUsers.isNotEmpty() || filteredRoles.isNotEmpty(),
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 200.dp)
                    .background(
                        color = cardColor,
                        shape = RoundedCornerShape(16.dp)
                    )
                    .border(
                        width = 1.dp,
                        color = textPrimary.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(16.dp)
                    )
                    .padding(8.dp)
                    .padding(bottom = 8.dp)
            ) {
                LazyColumn {
                    if (filteredRoles.isNotEmpty()) {
                        items(filteredRoles) { role ->
                            val roleColor = com.sharkord.android.utils.ColorUtils.parseColorOrNull(role.color) ?: accentColor

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val textBeforeAt = textBeforeCursor.substring(0, lastAtSymbolIndex)
                                        val textAfterCursor = inputText.text.substring(inputText.selection.start)
                                        val newText = "$textBeforeAt@${role.name} $textAfterCursor"
                                        val newCursor = textBeforeAt.length + role.name.length + 2
                                        onInputTextChanged(TextFieldValue(newText, TextRange(newCursor)))
                                    }
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(roleColor.copy(alpha = 0.2f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "@",
                                        color = roleColor,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = role.name,
                                    color = roleColor,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    if (filteredUsers.isNotEmpty()) {
                        items(filteredUsers) { user ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val textBeforeAt = textBeforeCursor.substring(0, lastAtSymbolIndex)
                                        val textAfterCursor = inputText.text.substring(inputText.selection.start)
                                        val newText = "$textBeforeAt@${user.name} $textAfterCursor"
                                        val newCursor = textBeforeAt.length + user.name.length + 2
                                        onInputTextChanged(TextFieldValue(newText, TextRange(newCursor)))
                                    }
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val avatarUrl = com.sharkord.android.data.network.SharkordClient.getFileUrl(user.avatar)
                                val avatarPainter = com.sharkord.android.ui.components.rememberAsyncImagePainter(avatarUrl, fallbackResourceId = null)
                                
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(SharkordTheme.colors.bgColor),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (avatarPainter != null) {
                                        Image(
                                            painter = avatarPainter,
                                            contentDescription = "User Avatar",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Text(
                                            text = user.name.take(1).uppercase(),
                                            color = SharkordTheme.colors.foregroundText,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = user.name,
                                    color = textPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }

        // Channel Reference List (#channel)
        AnimatedVisibility(
            visible = filteredChannels.isNotEmpty(),
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 200.dp)
                    .background(
                        color = cardColor,
                        shape = RoundedCornerShape(16.dp)
                    )
                    .border(
                        width = 1.dp,
                        color = textPrimary.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(16.dp)
                    )
                    .padding(8.dp)
                    .padding(bottom = 8.dp)
            ) {
                LazyColumn {
                    items(filteredChannels) { channel ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val textBeforeHash = textBeforeCursor.substring(0, lastHashSymbolIndex)
                                    val textAfterCursor = inputText.text.substring(inputText.selection.start)
                                    val newText = "$textBeforeHash#${channel.name} $textAfterCursor"
                                    val newCursor = textBeforeHash.length + channel.name.length + 2
                                    onInputTextChanged(TextFieldValue(newText, TextRange(newCursor)))
                                }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(accentColor.copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (channel.isVoice) "🔊" else "#",
                                    color = accentColor,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = channel.name,
                                color = textPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // Emoji & Custom Emote Shortcode Autocomplete (:shortcode)
        AnimatedVisibility(
            visible = filteredCustomEmojis.isNotEmpty() || filteredStandardEmojis.isNotEmpty(),
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp)
                    .padding(bottom = 6.dp)
                    .background(
                        color = cardColor,
                        shape = RoundedCornerShape(16.dp)
                    )
                    .border(
                        width = 1.dp,
                        color = textPrimary.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(16.dp)
                    )
                    .padding(8.dp)
            ) {
                LazyColumn {
                    if (filteredCustomEmojis.isNotEmpty()) {
                        items(filteredCustomEmojis, key = { "custom_ac_${it.id}" }) { emoji ->
                            val customUrl = SharkordClient.getFileUrl(emoji.file)
                            val painter = rememberAsyncImagePainter(customUrl)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        if (emojiColonIndex in 0..cursorIndex) {
                                            val textBeforeColon = textBeforeCursor.substring(0, emojiColonIndex)
                                            val selectionEnd = inputText.selection.end.coerceIn(cursorIndex, inputText.text.length)
                                            val textAfterCursor = inputText.text.substring(selectionEnd)
                                            val inserted = ":${emoji.name}: "
                                            val newText = "$textBeforeColon$inserted$textAfterCursor"
                                            val newCursor = textBeforeColon.length + inserted.length
                                            RecentEmojiPrefs.recordRecentCustomEmoji(context, emoji.name)
                                            onInputTextChanged(TextFieldValue(newText, TextRange(newCursor)))
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier.size(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (painter != null) {
                                        Image(
                                            painter = painter,
                                            contentDescription = emoji.name,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = ":${emoji.name}:",
                                    color = textPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = stringResource(id = R.string.common_customTab),
                                    color = textSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                    if (filteredStandardEmojis.isNotEmpty()) {
                        items(filteredStandardEmojis, key = { "std_ac_${it.shortcode}" }) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        if (emojiColonIndex in 0..cursorIndex) {
                                            val textBeforeColon = textBeforeCursor.substring(0, emojiColonIndex)
                                            val selectionEnd = inputText.selection.end.coerceIn(cursorIndex, inputText.text.length)
                                            val textAfterCursor = inputText.text.substring(selectionEnd)
                                            val inserted = "${item.emoji} "
                                            val newText = "$textBeforeColon$inserted$textAfterCursor"
                                            val newCursor = textBeforeColon.length + inserted.length
                                            onInputTextChanged(TextFieldValue(newText, TextRange(newCursor)))
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier.size(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = item.emoji,
                                        fontSize = 18.sp
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = ":${item.shortcode}:",
                                    color = textPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // input Field Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    color = cardColor,
                    shape = if (uiState.replyTarget != null || uiState.editingMessage != null) {
                        RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)
                    } else {
                        RoundedCornerShape(24.dp)
                    }
                )
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isRecording) {
                if (!isHoldToRecordMode) {
                    IconButton(onClick = { cancelRecording() }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Cancel",
                            tint = textSecondary
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .padding(start = if (isHoldToRecordMode) 12.dp else 8.dp)
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(Color.Red)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = String.format("%d:%02d", recordingTimer / 60, recordingTimer % 60),
                    color = textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = if (isHoldToRecordMode) Modifier else Modifier.weight(1f)
                )
                if (isHoldToRecordMode) {
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(
                        text = stringResource(id = R.string.chat_slideToCancel),
                        color = textSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                // left: Emoji Smiley button
                IconButton(onClick = {
                    onToggleEmojiPicker()
                    if (isEmojiPickerOpen) {
                        focusRequester.requestFocus()
                        keyboardController?.show()
                    }
                }) {
                    Icon(
                        imageVector = if (isEmojiPickerOpen) Icons.Default.Keyboard else Icons.Default.SentimentSatisfiedAlt,
                        contentDescription = "Emoji",
                        tint = if (isEmojiPickerOpen) accentColor else textSecondary
                    )
                }

                BasicTextField(
                    value = inputText,
                    onValueChange = onInputTextChanged,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester)
                        .padding(vertical = 8.dp),
                    textStyle = TextStyle(
                        color = textPrimary,
                        fontSize = 15.sp
                    ),
                    cursorBrush = SolidColor(accentColor),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Default
                    ),
                    keyboardActions = KeyboardActions(),
                    maxLines = 6,
                    decorationBox = { innerTextField ->
                        Box {
                            if (inputText.text.isEmpty()) {
                                Text(
                                    text = stringResource(id = R.string.chat_messageChannelPlaceholder, channelName),
                                    color = textMuted,
                                    fontSize = 15.sp
                                )
                            }
                            innerTextField()
                        }
                    }
                )

                // right: Attach Menu button
                IconButton(onClick = { isAttachmentMenuOpen = !isAttachmentMenuOpen }) {
                    Icon(
                        imageVector = if (isAttachmentMenuOpen) Icons.Default.Close else Icons.Default.Add,
                        contentDescription = "Attach Options",
                        tint = if (isAttachmentMenuOpen) accentColor else textSecondary
                    )
                }
            }

            // rightmost: Send or Mic
            val showSendButton = hasText || uiState.attachedFiles.isNotEmpty() || uiState.editingMessage != null || (isRecording && !isHoldToRecordMode)
            if (showSendButton) {
                IconButton(
                    onClick = { 
                        if (isRecording && !isHoldToRecordMode) {
                            stopAndSendRecording()
                        } else {
                            processMentionsAndSend(inputText.text)
                        }
                    },
                    enabled = !uiState.isSending
                ) {
                    if (uiState.isSending) {
                        CircularProgressIndicator(
                            color = accentColor,
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send",
                            tint = accentColor
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                var isLongPress = false
                                var dragCancelled = false
                                var currentDragX = 0f

                                val longPressTimeout = viewConfiguration.longPressTimeoutMillis
                                val longPressJob = coroutineScope.launch {
                                    delay(longPressTimeout)
                                    isLongPress = true
                                    isHoldToRecordMode = true
                                    if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                                        startRecording() 
                                    } else {
                                        audioPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                                    }
                                }

                                val pointerId = down.id
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val anyUp = event.changes.any { it.changedToUp() }

                                    if (anyUp) {
                                        longPressJob.cancel()
                                        if (isLongPress) {
                                            if (!dragCancelled) {
                                                stopAndSendRecording()
                                            }
                                        } else {
                                            // single Tap to Toggle record mode
                                            isHoldToRecordMode = false
                                            if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                                                startRecording() 
                                            } else {
                                                audioPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                                            }
                                        }
                                        break
                                    }

                                    if (isLongPress) {
                                        val change = event.changes.firstOrNull { it.id == pointerId }
                                        if (change != null) {
                                            val positionChange = change.positionChange()
                                            currentDragX += positionChange.x
                                            recordCancelDistance = currentDragX
                                            if (currentDragX < -200f && !dragCancelled) {
                                                dragCancelled = true
                                                cancelRecording()
                                            }
                                            change.consume()
                                        }
                                    }
                                }
                            }
                        }
                        .padding(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = "Record Voice Message",
                        tint = if (isRecording) Color.Red else textSecondary
                    )
                }
            }
        }
    }

    if (showCameraCapture) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showCameraCapture = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            CameraCaptureScreen(
                onPhotoCaptured = { name, uri ->
                    showCameraCapture = false
                    onFileUpload(name, uri.toString())
                },
                onVideoCaptured = { name, uri ->
                    showCameraCapture = false
                    onFileUpload(name, uri.toString())
                },
                onClose = {
                    showCameraCapture = false
                }
            )
        }
    }
}

@Composable
fun TypingDotsWave() {
    val dots = listOf(
        remember { androidx.compose.animation.core.Animatable(0f) },
        remember { androidx.compose.animation.core.Animatable(0f) },
        remember { androidx.compose.animation.core.Animatable(0f) }
    )

    dots.forEachIndexed { index, animatable ->
        LaunchedEffect(animatable) {
            kotlinx.coroutines.delay(index * 150L)
            animatable.animateTo(
                targetValue = 1f,
                animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                    animation = androidx.compose.animation.core.tween(400, easing = androidx.compose.animation.core.LinearEasing),
                    repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
                )
            )
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        dots.forEach { animatable ->
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .graphicsLayer { translationY = -animatable.value * 8.dp.toPx() }
                    .background(SharkordTheme.colors.primaryText.copy(alpha = 0.6f), CircleShape)
            )
        }
    }
}
