package com.sharkord.android.ui.home.components

import com.sharkord.android.ui.theme.SharkordTheme
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.core.text.HtmlCompat
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import com.sharkord.android.R
import com.sharkord.android.data.model.Channel
import com.sharkord.android.data.model.Emoji
import com.sharkord.android.data.model.Message
import com.sharkord.android.data.model.Role
import com.sharkord.android.data.model.User
import com.sharkord.android.ui.home.ChatViewModel
import com.sharkord.android.ui.home.ViewerAttachment
import com.sharkord.android.ui.home.adjacentAttachment
import com.sharkord.android.ui.home.components.chat.ChatInputBar
import com.sharkord.android.ui.home.components.chat.ChatTopBar
import com.sharkord.android.ui.home.components.chat.MediaLightboxViewer
import com.sharkord.android.ui.home.components.chat.MessageContextMenu
import com.sharkord.android.ui.home.components.chat.PinnedMessagesSheet
import androidx.compose.foundation.Image
import com.sharkord.android.ui.components.rememberAsyncImagePainter
import com.sharkord.android.data.network.SharkordClient
import kotlinx.coroutines.launch
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.HeadphonesBattery
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.VideoCall
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.ContentCopy


/**
 * Displays a channel and its attachment viewer. The chat stays composed behind the viewer
 * so dismissal can reveal the selected attachment before animating back to its thumbnail.
 *
 * @param channelId Channel whose messages and scroll position this panel displays.
 * @param targetMessageId Message to reveal and highlight, or null for normal channel entry.
 * @param jumpTrigger Change this value to repeat a jump to the same message.
 * @param channelName Display name for the chat header.
 * @param isDm Whether this conversation uses a direct message header.
 * @param dmUser Other participant shown in the direct message header, when available.
 * @param users Users available for resolving authors and mentions.
 * @param roles Server roles used for author styling and message permissions.
 * @param channels Channels available for resolving mentions.
 * @param customEmojis Server emoji available to the chat.
 * @param isActive Whether this panel handles Back and its viewer controls system navigation.
 * @param isTablet Whether to use the large-screen panel controls.
 * @param isChatFullScreen Whether the chat occupies the full panel area.
 * @param coveredLeft Width in pixels obscured by the left panel inside the chat bounds.
 *     Exclude any space already accounted for by the chat layout.
 * @param onVideoPanelSwipe Receives the signed horizontal displacement in pixels on release
 *     of a slow video swipe. Positive values indicate a rightward swipe.
 * @param onToggleFullScreen Switches between split and full-width chat, when available.
 * @param onBackClick Returns from the chat when no overlay handles Back.
 * @param onUserClick Opens the profile for the supplied user ID.
 * @param onChannelClick Navigates to the supplied channel ID.
 * @param modifier Applied to the panel containing the chat and viewer.
 * @param viewModel Owns chat state and the selected attachment for this channel.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ChatPanel(
    channelId: Int,
    targetMessageId: Int? = null,
    jumpTrigger: Long = 0L,
    channelName: String,
    isDm: Boolean = false,
    dmUser: User? = null,
    users: List<User>,
    roles: List<Role>,
    channels: List<Channel> = emptyList(),
    customEmojis: List<Emoji>,
    isActive: Boolean = true,
    isTablet: Boolean = false,
    isChatFullScreen: Boolean = false,
    coveredLeft: Int = 0,
    onVideoPanelSwipe: (Float) -> Unit = {},
    onToggleFullScreen: (() -> Unit)? = null,
    onBackClick: () -> Unit,
    onUserClick: (Int) -> Unit = {},
    onChannelClick: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: ChatViewModel = viewModel(key = "chat_$channelId")
) {
    val context = LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboard.current
    val bgColor = SharkordTheme.colors.bgColor
    val cardColor = SharkordTheme.colors.cardColor
    val textPrimary = SharkordTheme.colors.primaryText
    val textSecondary = SharkordTheme.colors.primaryText.copy(alpha = 0.5f)
    val textMuted = SharkordTheme.colors.primaryText.copy(alpha = 0.5f)
    val accentColor = SharkordTheme.colors.accentColor

    val uiState by viewModel.uiState.collectAsState()
    val listState = remember(channelId) { androidx.compose.foundation.lazy.LazyListState() }
    val viewing = uiState.viewingMedia
    // Keep the most recently viewed video only while browsing photos from its post.
    var lastVideo by remember(channelId, viewing?.messageId) { mutableStateOf<ViewerAttachment?>(null) }
    val viewerVideo = viewing?.takeIf { it.file.isVideo } ?: lastVideo
    var openingAttachment by remember(channelId) { mutableStateOf<ViewerAttachment?>(null) }
    val transition = remember(channelId, viewing) {
        ViewerTransition(
            opening = viewing != null && viewing == openingAttachment,
            thumbnailUrl = viewing?.let { SharkordClient.getFileUrl(it.file) }
        )
    }
    val coroutineScope = rememberCoroutineScope()
    var inputText by remember(channelId) { mutableStateOf(TextFieldValue("")) }

    val ownUserId = uiState.ownUserId

    var showMenuMessage by remember(channelId) { mutableStateOf<Message?>(null) }
    var showLinkMenuUrl by remember(channelId) { mutableStateOf<String?>(null) }
    var reactingToMessageId by remember(channelId) { mutableStateOf<Int?>(null) }
    var isEmojiPickerOpen by remember(channelId) { mutableStateOf(false) }
    var playingHighlightId by remember(channelId) { mutableStateOf<Int?>(null) }
    var isJumping by remember(channelId, jumpTrigger) { mutableStateOf(targetMessageId != null) }

    LaunchedEffect(playingHighlightId) {
        if (playingHighlightId != null) {
            isJumping = true
            kotlinx.coroutines.delay(2000)
            playingHighlightId = null
            isJumping = false
        }
    }

    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current

    // helper to close the keyboard and emoji picker
    val dismissInputPanel = {
        if (isEmojiPickerOpen) {
            isEmojiPickerOpen = false
        }
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    LaunchedEffect(showMenuMessage, uiState.showPinnedMessages) {
        if (showMenuMessage != null || uiState.showPinnedMessages) {
            dismissInputPanel()
        }
    }

    LaunchedEffect(isActive) {
        if (!isActive) {
            dismissInputPanel()
        }
    }

    val showChannelBeginning = uiState.hasReachedTop && uiState.messages.isNotEmpty()
    val headerOffset = if (showChannelBeginning) 1 else 0

    // initialize ViewModel
    LaunchedEffect(channelId, targetMessageId, jumpTrigger) {
        if (targetMessageId != null) {
            val index = uiState.messages.indexOfFirst { it.id == targetMessageId }
            if (index != -1) {
                // the message is already loaded. Scroll to it directly
                val viewportHeight = listState.layoutInfo.viewportSize.height
                // offset by roughly a third of the viewport height to position the target message
                // towards the center rather than stuck at the top/bottom edge
                val offset = if (viewportHeight > 0) -(viewportHeight / 3) else -500
                listState.scrollToItem(index + headerOffset, offset)
                playingHighlightId = targetMessageId
                return@LaunchedEffect
            }
        }
        viewModel.init(channelId, targetMessageId)
    }

    // jump to message
    val jumpTarget = uiState.jumpTargetMessageId
    LaunchedEffect(jumpTarget, uiState.messages) {
        if (jumpTarget != null && uiState.messages.isNotEmpty()) {
            val index = uiState.messages.indexOfFirst { it.id == jumpTarget }
            if (index != -1) {
                val viewportHeight = listState.layoutInfo.viewportSize.height
                // offset by roughly a third of the viewport height to position the target message
                // towards the center rather than stuck at the top/bottom edge
                val offset = if (viewportHeight > 0) -(viewportHeight / 3) else -500
                listState.scrollToItem(index + headerOffset, offset)
                playingHighlightId = jumpTarget
                kotlinx.coroutines.delay(50) // Prevent race condition with lastMessageId effect
                viewModel.clearJumpTarget()
            }
        }
    }

    // edit mode: populate input field
    LaunchedEffect(uiState.editingMessage) {
        val editing = uiState.editingMessage
        if (editing != null) {
            val text = com.sharkord.android.utils.MessageHtmlUtils.toEditableText(editing.content)
            inputText = TextFieldValue(text = text, selection = TextRange(text.length))
        } else {
            inputText = TextFieldValue("")
        }
    }

    // The spacer after the last message always fits, even when the message does not.
    val bottomIndex = headerOffset + uiState.messages.size
    val isAtBottom = !listState.canScrollForward
    var followingEnd by remember(listState) { mutableStateOf(false) }
    var unreadNewCount by remember(listState) { mutableIntStateOf(0) }
    var previousLastId by remember(listState) { mutableStateOf<Int?>(null) }

    suspend fun scrollToEnd(animate: Boolean) {
        followingEnd = true
        try {
            if (animate) listState.animateScrollToItem(bottomIndex)
            else listState.scrollToItem(bottomIndex)
        } finally {
            followingEnd = false
        }
    }

    val lastMessage = uiState.messages.lastOrNull()
    val lastMessageId = lastMessage?.id
    // Freeze the old layout's end state during composition. By the time the effect
    // runs, a tall new row can already have changed canScrollForward to true.
    val wasFollowingEnd = remember(listState, lastMessageId) {
        shouldFollowChatEnd(
            canScrollForward = listState.canScrollForward,
            followingEnd = followingEnd,
            scrollingBack = listState.isScrollInProgress && listState.lastScrolledBackward
        )
    }
    LaunchedEffect(listState, lastMessageId) {
        val previousId = previousLastId
        previousLastId = lastMessageId
        if (lastMessage == null || jumpTarget != null || isJumping) return@LaunchedEffect

        if (previousId == null) {
            scrollToEnd(animate = false)
            return@LaunchedEffect
        }
        // Removing the last message also changes its ID, but adds no unread messages.
        val newMessageCount = countNewMessages(uiState.messages.map { it.id }, previousId)
        if (newMessageCount == 0) return@LaunchedEffect
        if (!transition.closing && (wasFollowingEnd || lastMessage.userId == ownUserId)) {
            scrollToEnd(animate = true)
        } else {
            unreadNewCount += newMessageCount
        }
    }

    LaunchedEffect(listState, isAtBottom) {
        if (isAtBottom) unreadNewCount = 0
    }

    // A preview can grow over several layouts without changing the last message ID.
    // Track only idle layouts at the end. Shrinking content already clamps to the end.
    LaunchedEffect(listState, lastMessageId, isJumping, jumpTarget, transition) {
        if (lastMessageId == null || isJumping || jumpTarget != null) return@LaunchedEffect
        fun captureEndLayout(): ChatEndLayout {
            val layout = listState.layoutInfo
            return ChatEndLayout(
                layout.totalItemsCount,
                layout.viewportSize.width,
                layout.viewportSize.height,
                layout.visibleItemsInfo.associate { it.key to it.size }
            )
        }

        var endLayout: ChatEndLayout? = null
        snapshotFlow {
            if (listState.isScrollInProgress) null else listState.layoutInfo
        }.collect { layout ->
            val before = endLayout
            endLayout = null
            if (layout == null || listState.isScrollInProgress) return@collect
            if (!transition.closing && before != null && listState.canScrollForward && captureEndLayout().grewSince(before)) {
                listState.scrollToItem(layout.totalItemsCount - 1)
            }
            if (!listState.canScrollForward) endLayout = captureEndLayout()
        }
    }

    // LazyColumn anchors the first visible message by ID when history is prepended.
    // A second scrollToItem here would cancel an in-flight drag or fling.
    val firstVisibleIndex by remember(listState) { derivedStateOf { listState.firstVisibleItemIndex } }

    LaunchedEffect(firstVisibleIndex) {
        if (firstVisibleIndex <= 5 && !uiState.isLoadingHistory && !uiState.isLoadingOlder && !uiState.hasReachedTop) {
            viewModel.loadOlderMessages()
        }
    }



    // system back button interception
    BackHandler(enabled = isActive) {
        when {
            viewing != null -> transition.close()
            showMenuMessage != null          -> showMenuMessage = null
            isEmojiPickerOpen                -> isEmojiPickerOpen = false
            uiState.showPinnedMessages       -> viewModel.setPinnedMessagesVisible(false)
            else                             -> onBackClick()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {

            // top Bar
            ChatTopBar(
                channelName = channelName,
                isDm = isDm,
                dmUser = dmUser,
                showPinnedMessages = uiState.showPinnedMessages,
                onBackClick = onBackClick,
                onTogglePinnedMessages = { viewModel.setPinnedMessagesVisible(!uiState.showPinnedMessages) },
                isTablet = isTablet,
                isChatFullScreen = isChatFullScreen,
                onToggleFullScreen = onToggleFullScreen
            )

            // error Banner
            AnimatedVisibility(
                visible = uiState.errorMessage != null,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFEF4444).copy(alpha = 0.12f))
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .clickable {
                            val errorMsg = uiState.errorMessage
                            if (errorMsg != null) {
                                coroutineScope.launch {
                                    clipboard.setClipEntry(
                                        androidx.compose.ui.platform.ClipEntry(
                                            android.content.ClipData.newPlainText("error", errorMsg)
                                        )
                                    )
                                }
                                android.widget.Toast.makeText(context, context.getString(R.string.common_errorDetailsCopied), android.widget.Toast.LENGTH_SHORT).show()
                            }
                            viewModel.clearError()
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = uiState.errorMessage ?: "",
                        color = Color(0xFFEF4444),
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Text(text = "✕", color = Color(0xFFEF4444), fontSize = 13.sp)
                }
            }

            // message List Area
            // tapping anywhere in this area dismisses the keyboard,
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                when {
                    uiState.isLoadingHistory -> {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator(
                                color = accentColor,
                                modifier = Modifier.size(40.dp),
                                strokeWidth = 3.dp
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = stringResource(id = R.string.settings_modViewLoading),
                                color = textMuted,
                                fontSize = 14.sp
                            )
                        }
                    }

                    uiState.messages.isEmpty() && !uiState.isLoadingHistory -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                                    .background(cardColor),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "#",
                                    color = textPrimary,
                                    fontSize = 32.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = stringResource(id = R.string.chat_welcomeToChannel, channelName),
                                color = textPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(id = R.string.chat_channelBeginning, channelName),
                                color = textSecondary,
                                fontSize = 14.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    else -> {
                        LazyColumn(
                            state = listState,
                            modifier = transition.listModifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onTap = { dismissInputPanel() }
                                    )
                                },
                            contentPadding = PaddingValues(vertical = 8.dp)
                        ) {
                            if (showChannelBeginning) {
                                item(key = "top_reached") {
                                    Text(
                                        text = stringResource(id = R.string.chat_channelBeginningShort, channelName),
                                        color = textMuted,
                                        fontSize = 12.sp,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp)
                                    )
                                }
                            }

                            itemsIndexed(
                                items = uiState.messages,
                                key = { _, msg -> msg.id }
                            ) { index, message ->
                                val previousMessage = if (index > 0) uiState.messages[index - 1] else null
                                MessageItem(
                                    message = message,
                                    previousMessage = previousMessage,
                                    users = users,
                                    roles = roles,
                                    ownUserId = ownUserId,
                                    isHighlighted = message.id == playingHighlightId,
                                    fullscreenMediaId = viewing?.takeIf { it.messageId == message.id }?.file?.id,
                                    viewerOpen = viewing != null,
                                    viewerVideo = viewerVideo,
                                    thumbnailModifier = transition.thumbnailModifier,
                                    onUserClick = onUserClick,
                                    onChannelClick = onChannelClick,
                                    onLinkLongClick = { url -> showLinkMenuUrl = url },
                                    onLongClick = { target -> showMenuMessage = target },
                                    onReplyClick = { parentId ->
                                        val targetIndex = uiState.messages.indexOfFirst { it.id == parentId }
                                        if (targetIndex != -1) {
                                            val viewportHeight = listState.layoutInfo.viewportSize.height
                                            // offset by roughly a third of the viewport height to position the target message
                                            // towards the center rather than stuck at the top/bottom edge
                                            val offset = if (viewportHeight > 0) -(viewportHeight / 3) else -500
                                            coroutineScope.launch {
                                                listState.animateScrollToItem(targetIndex + headerOffset, offset)
                                                playingHighlightId = parentId
                                            }
                                        } else {
                                            android.widget.Toast.makeText(context, context.getString(R.string.chat_referencedMessageNotLoaded), android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    onReactionClick = { messageId, emoji ->
                                        viewModel.toggleReaction(messageId, emoji)
                                    },
                                    onMediaClick = { file ->
                                        if (file.isImage || file.isVideo) {
                                            dismissInputPanel()
                                            val attachment = ViewerAttachment(message.id, file)
                                            openingAttachment = attachment
                                            viewModel.setViewingMedia(attachment)
                                        } else {
                                            viewModel.downloadAndOpenFile(context, file)
                                        }
                                    },
                                    onMediaLongClick = { _ -> showMenuMessage = message }
                                )
                            }

                            item(key = "bottom_spacer") {
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                        }
                    }
                }

                // A temporary list item could become the scroll anchor and disappear on load.
                if (uiState.isLoadingOlder && firstVisibleIndex == 0) {
                    CircularProgressIndicator(
                        color = accentColor,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 12.dp)
                            .background(bgColor, CircleShape)
                            .padding(4.dp)
                            .size(24.dp),
                        strokeWidth = 2.dp
                    )
                }

                // new Messages Pill
                androidx.compose.animation.AnimatedVisibility(
                    visible = unreadNewCount > 0,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp),
                    enter = fadeIn() + androidx.compose.animation.slideInVertically { fullHeight -> fullHeight },
                    exit  = fadeOut() + androidx.compose.animation.slideOutVertically { fullHeight -> fullHeight }
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(accentColor)
                            .clickable {
                                coroutineScope.launch {
                                    scrollToEnd(animate = true)
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (unreadNewCount == 1) {
                                stringResource(id = R.string.chat_newMessageSingular)
                            } else {
                                stringResource(id = R.string.chat_newMessagesPlural, unreadNewCount)
                            },
                            color = SharkordTheme.colors.foregroundText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = SharkordTheme.colors.foregroundText,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // input Bar
            ChatInputBar(
                channelName = channelName,
                users = users,
                roles = roles,
                channels = channels,
                customEmojis = customEmojis,
                uiState = uiState,
                inputText = inputText,
                onInputTextChanged = { textVal ->
                    inputText = textVal
                    viewModel.onType(textVal.text)
                },
                onSend = { text ->
                    val editing = uiState.editingMessage
                    
                    var processedText = text

                    // Auto-link raw URLs outside <code>/<pre>/<a> blocks
                    processedText = com.sharkord.android.utils.MessageHtmlUtils.autoLinkOutsideCode(processedText)
                    // Single-pass replacement for custom emotes and standard :shortcodes: (skips HTML tags & URLs)
                    val customEmojisByName = if (customEmojis.isNotEmpty()) {
                        customEmojis.associateBy { it.name }
                    } else {
                        emptyMap()
                    }
                    processedText = EmojiMapper.replaceShortcodes(processedText) { name ->
                        val emoji = customEmojisByName[name] ?: return@replaceShortcodes null
                        val url = com.sharkord.android.data.network.SharkordClient.getFileUrl(emoji.file) ?: ""
                        com.sharkord.android.ui.home.components.chat.RecentEmojiPrefs.recordRecentCustomEmoji(context, emoji.name)
                        """<span class="emoji-image" data-type="emoji" data-name="${emoji.name}"><img src="$url" alt=":$name:" class="emoji-image"></span>"""
                    }

                    if (editing != null) {
                        viewModel.submitEdit(editing.id, processedText) {
                            inputText = TextFieldValue("")
                        }
                    } else {
                        viewModel.sendMessage(processedText) {
                            inputText = TextFieldValue("")
                        }
                    }
                },
                onCancelReply = { viewModel.setReplyTarget(null) },
                onCancelEdit = { viewModel.setEditingMessage(null) },
                onFileUpload = { name, uri -> viewModel.uploadAndAttachFile(context, name, uri) },
                onRemoveAttachment = { id -> viewModel.removeAttachedFile(id) },
                onSendAudioRecording = { name, bytes -> viewModel.sendAudioVoiceNote(name, bytes) },
                isEmojiPickerOpen = isEmojiPickerOpen,
                onToggleEmojiPicker = {
                    if (!isEmojiPickerOpen) {
                        isEmojiPickerOpen = true
                        keyboardController?.hide()
                    }
                }
            )

            showLinkMenuUrl?.let { url ->
                androidx.compose.material3.ModalBottomSheet(
                    onDismissRequest = { showLinkMenuUrl = null },
                    containerColor = SharkordTheme.colors.bgColor,
                    scrimColor = Color.Black.copy(alpha = 0.5f),
                    dragHandle = { androidx.compose.material3.BottomSheetDefaults.DragHandle(color = SharkordTheme.colors.primaryText.copy(alpha = 0.3f)) }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 24.dp)
                    ) {
                        Text(
                            text = url,
                            color = SharkordTheme.colors.primaryText,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                        Divider(color = SharkordTheme.colors.cardColor)
                        
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    try {
                                        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)))
                                    } catch (e: Exception) {}
                                    showLinkMenuUrl = null
                                }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.OpenInBrowser,
                                contentDescription = null,
                                tint = SharkordTheme.colors.primaryText,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(16.dp))
                            Text(
                                text = androidx.compose.ui.res.stringResource(com.sharkord.android.R.string.chat_openLink),
                                color = SharkordTheme.colors.primaryText,
                                fontSize = 16.sp
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    coroutineScope.launch {
                                        clipboard.setClipEntry(
                                            androidx.compose.ui.platform.ClipEntry(
                                                android.content.ClipData.newPlainText("url", url)
                                            )
                                        )
                                    }
                                    android.widget.Toast.makeText(context, context.getString(com.sharkord.android.R.string.chat_linkCopied), android.widget.Toast.LENGTH_SHORT).show()
                                    showLinkMenuUrl = null
                                }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = null,
                                tint = SharkordTheme.colors.primaryText,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(16.dp))
                            Text(
                                text = androidx.compose.ui.res.stringResource(com.sharkord.android.R.string.chat_copyLink),
                                color = SharkordTheme.colors.primaryText,
                                fontSize = 16.sp
                            )
                        }
                    }
                }
            }

            // bottom Panel (keyboard / emoji space)
            com.sharkord.android.ui.home.components.chat.ChatBottomPanel(
                isEmojiPickerOpen = isEmojiPickerOpen,
                onCloseEmojiPicker = { isEmojiPickerOpen = false },
                customEmojis = customEmojis,
                inputText = inputText,
                onInputTextChanged = { textVal ->
                    inputText = textVal
                },
                onType = { text -> viewModel.onType(text) },
                isAtBottom = isAtBottom && !isJumping,
                bottomIndex = bottomIndex,
                listState = listState,
                bgColor = bgColor,
                cardColor = cardColor,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accentColor = accentColor
            )
        }

        // pinned Messages Overlay
        if (uiState.showPinnedMessages) {
            PinnedMessagesSheet(
                isLoading = uiState.isLoadingPinned,
                pinnedMessages = uiState.pinnedMessages,
                users = users,
                onClose = { viewModel.setPinnedMessagesVisible(false) },
                onUnpin = { viewModel.togglePin(it, false) }
            )
        }

        // context Menu Overlay
        if (showMenuMessage != null) {
            val msg = showMenuMessage!!
            MessageContextMenu(
                message = msg,
                customEmojis = customEmojis,
                ownUserId = uiState.ownUserId,
                users = users,
                roles = roles,
                canPin = uiState.canPinMessage(roles, users),
                canManage = uiState.canManageMessage(msg, roles, users),
                onClose = { showMenuMessage = null },
                onReactionClick = { emoji -> viewModel.toggleReaction(msg.id, emoji) },
                onAddReactionClick = {
                    reactingToMessageId = msg.id
                    showMenuMessage = null
                },
                onReply = { viewModel.setReplyTarget(msg) },
                onTogglePin = { viewModel.togglePin(msg.id, !msg.pinned) },
                onEdit = { viewModel.setEditingMessage(msg) },
                onDelete = { viewModel.submitDelete(msg.id) },
                onDownloadFile = { file -> viewModel.downloadFile(context, file) },
                onShareFile = { file -> viewModel.shareFile(context, file) }
            )
        }

        if (reactingToMessageId != null) {
            com.sharkord.android.ui.emojipicker.presentation.EmojiPicker(
                open = true,
                colors = com.sharkord.android.ui.emojipicker.presentation.EmojiPickerDefaults.emojiPickerColors(
                    backgroundColor = cardColor,
                    textColor = textPrimary,
                    searchBarBackgroundColor = bgColor,
                    searchBarIconTint = textSecondary,
                    searchBarTextColor = textPrimary,
                    activeCategoryTint = accentColor,
                    inactiveCategoryTint = textSecondary
                ),
                onClose = { reactingToMessageId = null },
                onEmojiSelected = { emoji ->
                    val reactionChar = emoji.emoji
                    viewModel.toggleReaction(reactingToMessageId!!, reactionChar)
                    com.sharkord.android.ui.home.components.chat.RecentEmojiPrefs.recordRecentReaction(context, reactionChar)
                    reactingToMessageId = null
                },
                customEmojis = customEmojis,
                onCustomEmojiSelected = { customEmoji ->
                    viewModel.toggleReaction(reactingToMessageId!!, customEmoji.name)
                    com.sharkord.android.ui.home.components.chat.RecentEmojiPrefs.recordRecentReaction(context, customEmoji.name)
                    reactingToMessageId = null
                }
            )
        }

        // media Lightbox Overlay
        if (viewing != null) {
            val file = viewing.file
            if (file.isVideo) SideEffect { lastVideo = viewing }
            viewerVideo?.let { video ->
                SharkordClient.getFileUrl(video.file)?.let { url -> RetainViewerPlayer(url) }
            }
            LaunchedEffect(transition, transition.closing) {
                openingAttachment = null
                if (!transition.closing) {
                    transition.expandFromAttachment()
                    return@LaunchedEffect
                }
                val index = uiState.messages.indexOfFirst { message ->
                    message.id == viewing.messageId && message.files.any { it.id == file.id }
                }
                try {
                    if (index >= 0) transition.shrinkToAttachment(listState, viewing.messageId, index + headerOffset)
                } finally {
                    if (viewModel.uiState.value.viewingMedia == viewing) viewModel.setViewingMedia(null)
                }
            }
            key(viewing.messageId, file.id) {
                MediaLightboxViewer(
                    file = file,
                    modifier = with(transition) {
                        Modifier.viewerTransition(coveredLeft, outlineColor = textPrimary)
                    },
                    onAspectRatioChanged = { transition.mediaAspect = it },
                    isActive = isActive,
                    coveredLeft = coveredLeft,
                    onClose = transition::close,
                    onVideoPanelSwipe = { delta ->
                        if (isActive && !transition.closing) onVideoPanelSwipe(delta)
                    },
                    onBrowse = { next ->
                        if (!transition.closing) {
                            uiState.messages.adjacentAttachment(viewing, next)?.let(viewModel::setViewingMedia)
                        }
                    },
                    onDownload = { viewModel.downloadFile(context, file) },
                    onShare = { viewModel.shareFile(context, file) }
                )
            }
        }
    }
}
