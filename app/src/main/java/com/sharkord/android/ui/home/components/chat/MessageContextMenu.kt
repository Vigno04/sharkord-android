package com.sharkord.android.ui.home.components.chat

import android.annotation.SuppressLint
import com.sharkord.android.ui.theme.SharkordTheme
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Add
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sharkord.android.R
import com.sharkord.android.data.model.Emoji
import com.sharkord.android.data.model.Message
import com.sharkord.android.data.model.Role
import com.sharkord.android.data.model.User
import com.sharkord.android.data.network.SharkordClient
import com.sharkord.android.ui.components.rememberAsyncImagePainter

@OptIn(ExperimentalLayoutApi::class)
@SuppressLint("ModifierParameter")
@Composable
fun MessageContextMenu(
    message: Message,
    customEmojis: List<Emoji>,
    ownUserId: Int,
    users: List<User>,
    roles: List<Role>,
    canPin: Boolean,
    canManage: Boolean,
    onClose: () -> Unit,
    onReactionClick: (String) -> Unit,
    onAddReactionClick: () -> Unit,
    onReply: () -> Unit,
    onTogglePin: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDownloadFile: (com.sharkord.android.data.model.FileInfo) -> Unit = {},
    onShareFile: (com.sharkord.android.data.model.FileInfo) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val headerColor = SharkordTheme.colors.bgColor
    val textPrimary = SharkordTheme.colors.primaryText
    val textSecondary = SharkordTheme.colors.primaryText.copy(alpha = 0.5f)

    var showDeleteConfirm by remember { androidx.compose.runtime.mutableStateOf(false) }
    var showMoreActions by remember(message.id) { mutableStateOf(false) }
    val moreActions = rememberMoreActions(message)

    if (showMoreActions) {
        MoreActionsDialog(
            message = message,
            moreActions = moreActions,
            dismiss = onClose,
            onDismissRequest = { showMoreActions = false }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(id = R.string.common_deleteMessageTitle)) },
            text = { Text(stringResource(id = R.string.common_deleteMessageConfirm)) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onDelete()
                    onClose()
                }) {
                    Text(stringResource(id = R.string.common_deleteLabel), color = Color.Red)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(id = R.string.common_cancel), color = textPrimary)
                }
            },
            containerColor = headerColor,
            titleContentColor = textPrimary,
            textContentColor = textSecondary
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .clickable(onClick = onClose)
    ) {
        Card(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clickable(enabled = false, onClick = {}),
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            colors = CardDefaults.cardColors(containerColor = headerColor)
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                // quick Reactions Selection Row
                Text(
                    text = stringResource(id = R.string.common_addReaction),
                    color = textSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                val context = androidx.compose.ui.platform.LocalContext.current
                val recentReactions = remember { RecentEmojiPrefs.getRecentReactions(context) }
                val customEmojisByName = remember(customEmojis) {
                    customEmojis.associateBy { it.name }
                }
                val ownReactionKeys = remember(message.reactions, ownUserId) {
                    message.reactions
                        .filter { it.userId == ownUserId }
                        .flatMap { reaction ->
                            buildList {
                                reaction.emoji?.let {
                                    add(it)
                                    add(com.sharkord.android.ui.home.components.EmojiMapper.map(it))
                                }
                                reaction.file?.name?.let { add(it) }
                            }
                        }
                        .toSet()
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        recentReactions.forEach { reactionKey ->
                            val customEmoji = customEmojisByName[reactionKey]
                            val isActive = reactionKey in ownReactionKeys ||
                                (customEmoji == null && com.sharkord.android.ui.home.components.EmojiMapper.map(reactionKey) in ownReactionKeys)
                            val itemBg = if (isActive) {
                                SharkordTheme.colors.accentColor.copy(alpha = 0.2f)
                            } else {
                                Color.Transparent
                            }
                            val itemBorder = if (isActive) {
                                SharkordTheme.colors.accentColor.copy(alpha = 0.85f)
                            } else {
                                Color.Transparent
                            }

                            if (customEmoji != null) {
                                val customUrl = SharkordClient.getFileUrl(customEmoji.file)
                                val customPainter = rememberAsyncImagePainter(customUrl)
                                if (customPainter != null) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(itemBg)
                                            .border(1.5.dp, itemBorder, CircleShape)
                                            .clickable {
                                                RecentEmojiPrefs.recordRecentCustomEmoji(context, customEmoji.name)
                                                RecentEmojiPrefs.recordRecentReaction(context, customEmoji.name)
                                                onReactionClick(customEmoji.name)
                                                onClose()
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Image(
                                            painter = customPainter,
                                            contentDescription = customEmoji.name,
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                        )
                                    }
                                }
                            } else {
                                val char = com.sharkord.android.ui.home.components.EmojiMapper.map(reactionKey)
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(itemBg)
                                        .border(1.5.dp, itemBorder, CircleShape)
                                        .clickable {
                                            onReactionClick(reactionKey)
                                            RecentEmojiPrefs.recordRecentReaction(context, reactionKey)
                                            onClose()
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = char,
                                        fontSize = 24.sp
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(SharkordTheme.colors.foregroundText.copy(alpha = 0.1f))
                            .clickable {
                                onAddReactionClick()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Add Reaction",
                            tint = textPrimary
                        )
                    }
                }

                HorizontalDivider(color = SharkordTheme.colors.foregroundText.copy(alpha = 0.05f), modifier = Modifier.padding(vertical = 12.dp))

                // Message Actions
                val actionScrollState = rememberScrollState()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .actionBarScrollIndicator(actionScrollState, textPrimary)
                        .horizontalScroll(actionScrollState)
                        .padding(vertical = 4.dp, horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // reply
                    IconButton(
                        onClick = {
                            onReply()
                            onClose()
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = "Reply", tint = textPrimary)
                    }

                    // pin
                    if (canPin) {
                        IconButton(
                            onClick = {
                                onTogglePin()
                                onClose()
                            }
                        ) {
                            Icon(Icons.Default.PushPin, contentDescription = "Pin", tint = if (message.pinned) SharkordTheme.colors.accentColor else textPrimary)
                        }
                    }

                    // edit
                    if (canManage && message.editable) {
                        IconButton(
                            onClick = {
                                onEdit()
                                onClose()
                            }
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit", tint = textPrimary)
                        }
                    }

                    // delete
                    if (canManage) {
                        IconButton(
                            onClick = { showDeleteConfirm = true }
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color.Red.copy(alpha = 0.8f))
                        }
                    }

                    // download and share
                    message.files.firstOrNull()?.let { file ->
                        IconButton(
                            onClick = {
                                onDownloadFile(file)
                                onClose()
                            }
                        ) {
                            Icon(Icons.Default.Download, contentDescription = "Download", tint = textPrimary)
                        }

                        IconButton(
                            onClick = {
                                onShareFile(file)
                                onClose()
                            }
                        ) {
                            Icon(Icons.Default.Share, contentDescription = "Share", tint = textPrimary)
                        }
                    }

                    if (moreActions != null) {
                        IconButton(onClick = { showMoreActions = true }) {
                            Icon(
                                Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.common_moreActions),
                                tint = textPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Keeps a scrollbar visible in the action bar's bottom padding while the icons overflow.
 * Apply before [horizontalScroll] so the track stays fixed to the viewport.
 *
 * Foundation exposes `ScrollIndicatorState`, but Material 3 1.4.0 lacks a scrollbar.
 * After upgrading to Material 3 1.5.0 or later, replace this with
 * `Modifier.nonInteractiveScrollbar` using `Orientation.Horizontal` and `isFadeEnabled = false`.
 */
private fun Modifier.actionBarScrollIndicator(
    state: ScrollState,
    color: Color,
) = drawBehind {
    val maxScroll = state.maxValue
    if (maxScroll == 0 || state.viewportSize == 0) return@drawBehind

    val scale = size.width / (state.viewportSize.toFloat() + maxScroll)
    val offset =
        if (layoutDirection == LayoutDirection.Rtl) maxScroll - state.value else state.value
    val height = 3.dp.toPx()
    val top = size.height - height
    val radius = CornerRadius(height / 2)
    drawRoundRect(
        color = color.copy(alpha = 0.12f),
        topLeft = Offset(0f, top),
        size = Size(size.width, height),
        cornerRadius = radius
    )
    drawRoundRect(
        color = color.copy(alpha = 0.5f),
        topLeft = Offset(offset * scale, top),
        size = Size(state.viewportSize * scale, height),
        cornerRadius = radius
    )
}
