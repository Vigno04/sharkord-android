package com.sharkord.android.ui.home.components

import android.annotation.SuppressLint
import com.sharkord.android.ui.theme.SharkordTheme
import android.content.ClipboardManager
import android.media.MediaPlayer
 import android.net.Uri
import android.util.Log
import android.widget.VideoView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import com.sharkord.android.data.model.MessageMetadata
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.ui.res.stringResource
import com.sharkord.android.R
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.sharkord.android.utils.HtmlNode
import com.sharkord.android.utils.MessageHtmlParser
import com.sharkord.android.utils.MessageHtmlUtils
import com.sharkord.android.data.model.Message
import com.sharkord.android.data.model.Role
import com.sharkord.android.data.model.User
import com.sharkord.android.data.network.ConnectionState
import com.sharkord.android.data.network.SharkordClient
import com.sharkord.android.ui.components.AsyncImageState
import com.sharkord.android.ui.components.rememberAsyncImagePainter
import com.sharkord.android.ui.components.rememberAsyncImageState
import com.sharkord.android.ui.components.rememberVideoThumbnailState
import com.sharkord.android.ui.home.ViewerAttachment
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.PointerEventPass
import kotlin.math.abs
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.drawBehind
import androidx.core.content.getSystemService
import androidx.core.net.toUri

private fun collectNodePlainText(nodes: List<HtmlNode>, out: StringBuilder, includeEmojiImgs: Boolean = false) {
    for (node in nodes) {
        when (node) {
            is HtmlNode.Text -> out.append(node.value)
            is HtmlNode.Element -> when (node.tag) {
                "br" -> out.append('\n')
                "img" -> if (includeEmojiImgs) {
                    val alt = node.attrs["alt"].orEmpty()
                    if (alt.isNotEmpty()) out.append(alt)
                }
                else -> collectNodePlainText(node.children, out, includeEmojiImgs)
            }
        }
    }
}

private fun hasCustomEmojiImg(nodes: List<HtmlNode>): Boolean {
    for (node in nodes) {
        if (node is HtmlNode.Element) {
            if (node.tag == "img" && !node.attrs["src"].isNullOrEmpty()) return true
            if (node.tag != "pre" && node.tag != "code" && hasCustomEmojiImg(node.children)) return true
        }
    }
    return false
}

private fun appendCodeNodesVerbatim(nodes: List<HtmlNode>, out: androidx.compose.ui.text.AnnotatedString.Builder) {
    for (node in nodes) {
        when (node) {
            is HtmlNode.Text -> out.append(node.value.replace("\r\n", "\n").replace('\r', '\n'))
            is HtmlNode.Element -> when (node.tag) {
                "br" -> out.append('\n')
                else -> appendCodeNodesVerbatim(node.children, out)
            }
        }
    }
}

private fun trimOuterNewlines(nodes: List<HtmlNode>): List<HtmlNode> {
    if (nodes.isEmpty()) return nodes
    val mutable = nodes.toMutableList()
    while (mutable.isNotEmpty()) {
        val first = mutable.first()
        if (first is HtmlNode.Text) {
            val trimmed = first.value.trimStart('\r', '\n')
            if (trimmed.isEmpty()) {
                mutable.removeAt(0)
                continue
            } else if (trimmed.length != first.value.length) {
                mutable[0] = HtmlNode.Text(trimmed)
            }
        }
        break
    }
    while (mutable.isNotEmpty()) {
        val last = mutable.last()
        if (last is HtmlNode.Text) {
            val trimmed = last.value.trimEnd('\r', '\n')
            if (trimmed.isEmpty()) {
                mutable.removeAt(mutable.lastIndex)
                continue
            } else if (trimmed.length != last.value.length) {
                mutable[mutable.lastIndex] = HtmlNode.Text(trimmed)
            }
        }
        break
    }
    return mutable
}

private fun hasNonEmptyFollowingSibling(nodes: List<HtmlNode>, index: Int): Boolean {
    for (i in index + 1 until nodes.size) {
        when (val sibling = nodes[i]) {
            is HtmlNode.Text -> if (sibling.value.isNotEmpty()) return true
            is HtmlNode.Element -> return true
        }
    }
    return false
}

private fun androidx.compose.ui.text.AnnotatedString.Builder.appendSegmentWithMentions(
    segment: String,
    roles: List<Role>,
    users: List<User>,
    accentColor: Color,
    accentBgColor: Color
) {
    if (segment.isEmpty()) return
    if (!segment.contains("@")) {
        append(segment)
        return
    }

    val sortedRoles = roles.filter { it.name.isNotBlank() }.sortedByDescending { it.name.length }
    val sortedUsers = users.filter { it.name.isNotBlank() }.sortedByDescending { it.name.length }

    val rolePatterns = sortedRoles.map { "(?<=^|\\s)@${Regex.escape(it.name)}(?=\\s|$|\\p{Punct})" }
    val userPatterns = sortedUsers.map { "(?<=^|\\s)@${Regex.escape(it.name)}(?=\\s|$|\\p{Punct})" }

    val allPatterns = (rolePatterns + userPatterns)
    if (allPatterns.isEmpty()) {
        append(segment)
        return
    }

    val combinedMentionRegex = Regex(allPatterns.joinToString("|"), RegexOption.IGNORE_CASE)
    var cur = 0
    combinedMentionRegex.findAll(segment).forEach { m ->
        append(segment.substring(cur, m.range.first))
        val mentionText = m.value
        val rawName = mentionText.removePrefix("@")
        val role = sortedRoles.find { it.name.equals(rawName, ignoreCase = true) }
        if (role != null) {
            val roleColor = com.sharkord.android.utils.ColorUtils.parseColorOrNull(role.color) ?: accentColor
            val annotationIndex = pushStringAnnotation(tag = "role_mention", annotation = role.id.toString())
            pushStyle(androidx.compose.ui.text.SpanStyle(
                color = roleColor,
                background = roleColor.copy(alpha = 0.18f),
                fontWeight = FontWeight.Bold
            ))
            append(mentionText)
            pop(annotationIndex)
        } else {
            val user = sortedUsers.find { it.name.equals(rawName, ignoreCase = true) }
            if (user != null) {
                val annotationIndex = pushStringAnnotation(tag = "mention", annotation = user.id.toString())
                pushStyle(androidx.compose.ui.text.SpanStyle(
                    color = accentColor,
                    background = accentBgColor,
                    fontWeight = FontWeight.Bold
                ))
                append(mentionText)
                pop(annotationIndex)
            } else {
                append(mentionText)
            }
        }
        cur = m.range.last + 1
    }
    append(segment.substring(cur))
}

/**
 * Renders a chat message and its attachments. Only the selected attachment supplies the
 * thumbnail bounds for the viewer transition, even if another post uses the same file.
 *
 * @param message Message to render.
 * @param previousMessage Preceding message used to group consecutive posts by the same author.
 * @param users Users available for resolving the author and mentions.
 * @param roles Server roles used to determine the author’s display color.
 * @param ownUserId Signed-in user ID for distinguishing the user's own messages.
 * @param isHighlighted Whether to highlight this row after a jump.
 * @param modifier Applied to the message row.
 * @param fullscreenMediaId Selected file ID when the viewer targets this message, otherwise null.
 * @param viewerOpen Whether a viewer session is active, including while browsing images.
 * @param viewerVideo Video held by the viewer for the current post, or null when only
 *     inline players can keep playback alive.
 * @param thumbnailModifier Applied to the selected thumbnail to measure its transition bounds.
 * @param onLongClick Receives the message when the row is long-pressed.
 * @param onReplyClick Receives the ID of the original message when its reply preview is tapped.
 * @param onReactionClick Receives the message ID and emoji code of the tapped reaction.
 * @param onMediaClick Receives the attachment to open or download.
 * @param onMediaLongClick Receives the long-pressed attachment.
 * @param onUserClick Receives the selected user ID.
 * @param onChannelClick Receives the selected channel ID.
 * @param onLinkLongClick Receives the URL of the long-pressed link.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@SuppressLint("ModifierParameter")
@Composable
fun MessageItem(
    message: Message,
    previousMessage: Message?,
    users: List<User>,
    roles: List<Role>,
    ownUserId: Int,
    isHighlighted: Boolean = false,
    modifier: Modifier = Modifier,
    fullscreenMediaId: String? = null,
    viewerOpen: Boolean = false,
    viewerVideo: ViewerAttachment? = null,
    thumbnailModifier: Modifier = Modifier,
    onLongClick: (Message) -> Unit = {},
    onReplyClick: (Int) -> Unit = {},
    onReactionClick: (Int, String) -> Unit = { _, _ -> },
    onMediaClick: (com.sharkord.android.data.model.FileInfo) -> Unit = {},
    onMediaLongClick: (com.sharkord.android.data.model.FileInfo) -> Unit = {},
    onUserClick: (Int) -> Unit = {},
    onChannelClick: (Int) -> Unit = {},
    onLinkLongClick: (String) -> Unit = {}
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val bgColor = SharkordTheme.colors.bgColor
    val textPrimary = SharkordTheme.colors.primaryText
    val textSecondary = SharkordTheme.colors.primaryText.copy(alpha = 0.5f)
    val textMuted = SharkordTheme.colors.primaryText.copy(alpha = 0.5f)

    val author = users.find { it.id == message.userId }

    // show the avatar + author header only when this is the first message in a consecutive run
    val showHeader = previousMessage == null
        || previousMessage.userId != message.userId
        || (message.createdAt - previousMessage.createdAt) > TimeUnit.MINUTES.toMillis(5)
        || message.replyTo != null

    val isLight = SharkordTheme.colors.isLight
    // resolve author's top-role color
    val nameColor = remember(author, roles, isLight) {
        val authorRoleIds = author?.roleIds ?: emptyList()
        val topRole = roles
            .filter { it.id in authorRoleIds }
            .maxByOrNull { it.position }
        val hex = topRole?.color?.takeIf { it.isNotBlank() && it != "#99AAB5" }
        if (hex != null) {
            val rawColor = com.sharkord.android.utils.ColorUtils.parseColorOrNull(hex) ?: textPrimary
            // In light mode, if the role color is very bright (e.g. white or yellow), fallback to the default text color for contrast
            if (isLight && rawColor.luminance() > 0.8f) {
                textPrimary
            } else {
                rawColor
            }
        } else {
            textPrimary
        }
    }

    // Parse message HTML into a clean AST once per message content change.
    val parsedNodes = remember(message.content) {
        MessageHtmlParser.parse(message.content)
    }
    val messageBlocks = remember(parsedNodes) {
        MessageHtmlUtils.splitMessageBlocks(parsedNodes)
    }

    val accentColor = SharkordTheme.colors.accentColor
    val accentBgColor = SharkordTheme.colors.accentColor.copy(alpha = 0.15f)
    val codeBgColor = SharkordTheme.colors.foregroundText.copy(alpha = 0.10f)
    val codeBlockBgColor = SharkordTheme.colors.cardColor
    val codeBlockBorderColor = SharkordTheme.colors.foregroundText.copy(alpha = 0.10f)

    val isOnlyRichText = messageBlocks.size == 1 && messageBlocks.first() is MessageHtmlUtils.MessageBlock.RichText
    val nonEmojiText = remember(parsedNodes) {
        buildString { collectNodePlainText(parsedNodes, this, includeEmojiImgs = false) }.trim()
    }
    val hasEmojiImgs = remember(parsedNodes) {
        hasCustomEmojiImg(parsedNodes)
    }
    val isCustomEmojiOnly = remember(isOnlyRichText, nonEmojiText, hasEmojiImgs) {
        isOnlyRichText && hasEmojiImgs && nonEmojiText.isEmpty()
    }

    val isEmojiOnly = remember(isOnlyRichText, nonEmojiText, hasEmojiImgs) {
        if (!isOnlyRichText) {
            false
        } else if (nonEmojiText.isEmpty() && hasEmojiImgs) {
            true // Only custom emojis
        } else if (nonEmojiText.isNotEmpty()) {
            EmojiMapper.isEmojiOnly(nonEmojiText) // Check if remaining text is only unicode emojis
        } else {
            false
        }
    }

    @Composable
    fun rememberRichTextAnnotated(nodes: List<HtmlNode>): Pair<androidx.compose.ui.text.AnnotatedString, Map<String, InlineTextContent>> {
        return remember(nodes, isCustomEmojiOnly, accentColor, accentBgColor, codeBgColor, roles, users) {
            val inlineMap = mutableMapOf<String, InlineTextContent>()
            var emojiCounter = 0

            val annotated = buildAnnotatedString {
                fun appendNodes(list: List<HtmlNode>) {
                    list.forEachIndexed { index, node ->
                        when (node) {
                            is HtmlNode.Text -> {
                                appendSegmentWithMentions(node.value, roles, users, accentColor, accentBgColor)
                            }
                            is HtmlNode.Element -> when (node.tag) {
                                "br" -> append('\n')
                                "p", "div" -> {
                                    val before = length
                                    appendNodes(node.children)
                                    if (length > before && hasNonEmptyFollowingSibling(list, index)) {
                                        append('\n')
                                    }
                                }
                                "li" -> {
                                    append("• ")
                                    appendNodes(node.children)
                                    if (hasNonEmptyFollowingSibling(list, index)) {
                                        append('\n')
                                    }
                                }
                                "blockquote" -> {
                                    val styleIdx = pushStyle(
                                        androidx.compose.ui.text.SpanStyle(
                                            color = textMuted,
                                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                                        )
                                    )
                                    append("▎ ")
                                    appendNodes(node.children)
                                    pop(styleIdx)
                                    if (hasNonEmptyFollowingSibling(list, index)) {
                                        append('\n')
                                    }
                                }
                                "pre" -> {
                                    val styleIdx = pushStyle(
                                        androidx.compose.ui.text.SpanStyle(
                                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                            background = codeBgColor
                                        )
                                    )
                                    appendCodeNodesVerbatim(trimOuterNewlines(node.children), this)
                                    pop(styleIdx)
                                }
                                "code" -> {
                                    val styleIdx = pushStyle(
                                        androidx.compose.ui.text.SpanStyle(
                                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                            background = codeBgColor
                                        )
                                    )
                                    appendCodeNodesVerbatim(node.children, this)
                                    pop(styleIdx)
                                }
                                "strong", "b" -> {
                                    val styleIdx = pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold))
                                    appendNodes(node.children)
                                    pop(styleIdx)
                                }
                                "em", "i" -> {
                                    val styleIdx = pushStyle(
                                        androidx.compose.ui.text.SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
                                    )
                                    appendNodes(node.children)
                                    pop(styleIdx)
                                }
                                "s", "del", "strike" -> {
                                    val styleIdx = pushStyle(
                                        androidx.compose.ui.text.SpanStyle(
                                            textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough
                                        )
                                    )
                                    appendNodes(node.children)
                                    pop(styleIdx)
                                }
                                "u" -> {
                                    val styleIdx = pushStyle(
                                        androidx.compose.ui.text.SpanStyle(
                                            textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline
                                        )
                                    )
                                    appendNodes(node.children)
                                    pop(styleIdx)
                                }
                                "a" -> {
                                    val url = node.attrs["href"]
                                    if (!url.isNullOrEmpty()) {
                                        val annotationIdx = pushStringAnnotation(tag = "URL", annotation = url)
                                        pushStyle(
                                            androidx.compose.ui.text.SpanStyle(
                                                color = accentColor,
                                                textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline
                                            )
                                        )
                                        appendNodes(node.children)
                                        pop(annotationIdx)
                                    } else {
                                        appendNodes(node.children)
                                    }
                                }
                                "img" -> {
                                    val alt = node.attrs["alt"].orEmpty()
                                    val src = node.attrs["src"].orEmpty()
                                    if (src.isNotEmpty()) {
                                        val id = "emoji_${emojiCounter++}"
                                        val safeAlt = alt.ifEmpty { "emoji" }
                                        appendInlineContent(id, safeAlt)

                                        val size = if (isCustomEmojiOnly) 48.sp else 24.sp
                                        inlineMap[id] = InlineTextContent(
                                            Placeholder(width = size, height = size, placeholderVerticalAlign = PlaceholderVerticalAlign.Center)
                                        ) {
                                            val fullUrl = if (src.startsWith("http")) src else "${SharkordClient.currentServerUrl}$src"
                                            val painter = rememberAsyncImagePainter(fullUrl)
                                            if (painter != null) {
                                                Image(painter = painter, contentDescription = alt, modifier = Modifier.fillMaxSize())
                                            } else {
                                                Text(text = alt, fontSize = size * 0.5f)
                                            }
                                        }
                                    }
                                }
                                "span" -> when (node.dataType) {
                                    "mention" -> {
                                        val userId = node.attrs["data-user-id"].orEmpty()
                                        val usernameText = buildString { collectNodePlainText(node.children, this) }
                                        if (userId.isNotEmpty()) {
                                            val annotationIdx = pushStringAnnotation(tag = "mention", annotation = userId)
                                            pushStyle(
                                                androidx.compose.ui.text.SpanStyle(
                                                    color = accentColor,
                                                    background = accentBgColor,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            )
                                            append(usernameText)
                                            pop(annotationIdx)
                                        } else {
                                            appendNodes(node.children)
                                        }
                                    }
                                    "role-mention" -> {
                                        val roleId = node.attrs["data-role-id"].orEmpty()
                                        val roleNameText = buildString { collectNodePlainText(node.children, this) }
                                        val matchedRole = roles.find { it.id == roleId.toIntOrNull() }
                                            ?: roles.find { it.name.equals(roleNameText.removePrefix("@").trim(), ignoreCase = true) }
                                        val roleColor = com.sharkord.android.utils.ColorUtils.parseColorOrNull(matchedRole?.color) ?: accentColor

                                        val annotationIdx = pushStringAnnotation(tag = "role_mention", annotation = (matchedRole?.id ?: roleId).toString())
                                        pushStyle(
                                            androidx.compose.ui.text.SpanStyle(
                                                color = roleColor,
                                                background = roleColor.copy(alpha = 0.18f),
                                                fontWeight = FontWeight.Bold
                                            )
                                        )
                                        val displayText = if (roleNameText.isNotBlank()) {
                                            if (roleNameText.startsWith("@")) roleNameText else "@$roleNameText"
                                        } else {
                                            "@${matchedRole?.name ?: "Role"}"
                                        }
                                        append(displayText)
                                        pop(annotationIdx)
                                    }
                                    "channel-reference" -> {
                                        val chId = node.attrs["data-channel-id"].orEmpty()
                                        val chNameText = buildString { collectNodePlainText(node.children, this) }
                                        val annotationIdx = pushStringAnnotation(tag = "channel_ref", annotation = chId)
                                        pushStyle(
                                            androidx.compose.ui.text.SpanStyle(
                                                color = accentColor,
                                                background = accentBgColor,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        )
                                        append(chNameText.ifEmpty { "#channel" })
                                        pop(annotationIdx)
                                    }
                                    else -> appendNodes(node.children)
                                }
                                else -> appendNodes(node.children)
                            }
                        }
                    }
                }

                appendNodes(nodes)
            }
            annotated to inlineMap
        }
    }

    val timestamp by produceState(initialValue = formatTimestamp(message.createdAt), message.createdAt) {
        while (true) {
            delay(30_000)
            value = formatTimestamp(message.createdAt)
        }
    }

    val highlightColor = SharkordTheme.colors.foregroundText.copy(alpha = 0.08f)
    val transparentHighlight = Color(0x00FFFFFF)
    val animatableColor = remember { androidx.compose.animation.Animatable(transparentHighlight) }
    
    LaunchedEffect(isHighlighted) {
        if (isHighlighted) {
            animatableColor.animateTo(highlightColor, androidx.compose.animation.core.tween(300))
            animatableColor.animateTo(transparentHighlight, androidx.compose.animation.core.tween(300))
        } else {
            animatableColor.snapTo(transparentHighlight)
        }
    }

    val interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(animatableColor.value)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = androidx.compose.foundation.LocalIndication.current,
                onLongClick = { onLongClick(message) },
                onClick = {}
            )
    ) {
        // if it is a reply, render the curved connection line and original message preview
        if (message.replyTo != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onReplyClick(message.replyTo.id) }
                    .padding(start = 12.dp, top = 6.dp, bottom = 2.dp)
            ) {
                // curved connecting thread
                Canvas(
                    modifier = Modifier
                        .width(36.dp)
                        .height(20.dp)
                ) {
                    val startX = 16.dp.toPx()
                    val path = Path().apply {
                        moveTo(size.width, size.height / 2f)
                        quadraticTo(startX, size.height / 2f, startX, size.height)
                    }
                    drawPath(
                        path = path,
                        color = Color(0xFF4F545C),
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                // resolve target author for the reply preview
                val replyAuthor = users.find { it.id == message.replyTo.userId }

                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF3A3A3A)),
                    contentAlignment = Alignment.Center
                ) {
                    val replyAvatarUrl = SharkordClient.getFileUrl(replyAuthor?.avatar)
                    val replyAvatarState = rememberAsyncImageState(replyAvatarUrl)
                    when (replyAvatarState) {
                        is AsyncImageState.Success -> Image(
                            painter = replyAvatarState.painter,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        is AsyncImageState.Loading -> CircularProgressIndicator(
                            color = SharkordTheme.colors.accentColor,
                            modifier = Modifier.size(8.dp),
                            strokeWidth = 1.dp
                        )
                        else -> Text(
                            text = (replyAuthor?.name ?: "?").take(1).uppercase(),
                            color = textPrimary,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                Text(
                    text = replyAuthor?.name ?: "Unknown",
                    color = textSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.width(8.dp))

                val replyPlainContent = remember(message.replyTo.content) {
                    com.sharkord.android.utils.MessageHtmlUtils.toPlainPreview(message.replyTo.content)
                }

                Text(
                    text = replyPlainContent,
                    color = textMuted,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 12.dp,
                    end = 12.dp,
                    top = if (showHeader && message.replyTo == null) 12.dp else 2.dp,
                    bottom = 0.dp
                ),
            verticalAlignment = Alignment.Top
        ) {
            // left column: avatar or spacer
            if (showHeader) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF3A3A3A))
                        .then(if (message.userId != ownUserId) Modifier.clickable { onUserClick(message.userId) } else Modifier),
                    contentAlignment = Alignment.Center
                ) {
                    val avatarUrl = SharkordClient.getFileUrl(author?.avatar)
                    val avatarState = rememberAsyncImageState(avatarUrl)
                    when (avatarState) {
                        is AsyncImageState.Success -> Image(
                            painter = avatarState.painter,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        is AsyncImageState.Loading -> CircularProgressIndicator(
                            color = SharkordTheme.colors.accentColor,
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        else -> {
                            // empty (no avatar) or Failure — show initials
                            val initials = getInitials(author?.name ?: "?")
                            val bgColor = getUsernameColor(author?.name ?: "?")
                            Box(
                                modifier = Modifier.fillMaxSize().background(bgColor),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = initials,
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            } else {
                // compact mode — reserve the same width as the avatar column so text aligns
                Spacer(modifier = Modifier.width(40.dp))
            }

            Spacer(modifier = Modifier.width(12.dp))

            // right column: header (name + time) and content
            Column(modifier = Modifier.weight(1f)) {
                if (showHeader) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = author?.name ?: "Unknown",
                            color = nameColor,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .then(if (message.userId != ownUserId) Modifier.clickable { onUserClick(message.userId) } else Modifier)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = timestamp,
                            color = textMuted,
                            fontSize = 11.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                }

                if (messageBlocks.isNotEmpty()) {
                    val fontSize = if (isEmojiOnly) 36.sp else 15.sp
                    val lineHeight = if (isEmojiOnly) 44.sp else 21.sp
                    val linkHighlightColor = SharkordTheme.colors.accentColor.copy(alpha = 0.3f)
                    val coroutineScope = rememberCoroutineScope()
                    val currentMessage by rememberUpdatedState(message)
                    val currentOnLongClick by rememberUpdatedState(onLongClick)
                    val currentOnLinkLongClick by rememberUpdatedState(onLinkLongClick)
                    val currentOnUserClick by rememberUpdatedState(onUserClick)
                    val currentOnChannelClick by rememberUpdatedState(onChannelClick)

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        messageBlocks.forEachIndexed { blockIndex, block ->
                            key(blockIndex) {
                                when (block) {
                                    is MessageHtmlUtils.MessageBlock.RichText -> {
                                    val (annotatedContent, inlineContentMap) = rememberRichTextAnnotated(block.nodes)
                                    if (annotatedContent.isNotEmpty()) {
                                        var textLayoutResult by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
                                        var pressedUrl by remember { mutableStateOf<String?>(null) }
                                        val currentAnnotatedContent by rememberUpdatedState(annotatedContent)

                                        Text(
                                            text = annotatedContent,
                                            color = textPrimary,
                                            fontSize = fontSize,
                                            lineHeight = lineHeight,
                                            inlineContent = inlineContentMap,
                                            onTextLayout = { textLayoutResult = it },
                                            modifier = Modifier
                                                .drawBehind {
                                                    if (pressedUrl != null) {
                                                        textLayoutResult?.let { layout ->
                                                            val annotations = annotatedContent.getStringAnnotations(tag = "URL", start = 0, end = annotatedContent.length)
                                                                .filter { it.item == pressedUrl }
                                                            for (annotation in annotations) {
                                                                val path = layout.getPathForRange(annotation.start, annotation.end)
                                                                drawPath(
                                                                    path = path,
                                                                    color = linkHighlightColor
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                                .pointerInput(annotatedContent) {
                                                    detectTapGestures(
                                                        onPress = { pos ->
                                                            var urlAtPos: String? = null
                                                            textLayoutResult?.let { layoutResult ->
                                                                val offset = layoutResult.getOffsetForPosition(pos)
                                                                urlAtPos = currentAnnotatedContent.getStringAnnotations(tag = "URL", start = offset, end = offset).firstOrNull()?.item
                                                                if (urlAtPos != null) pressedUrl = urlAtPos
                                                            }

                                                            val press = androidx.compose.foundation.interaction.PressInteraction.Press(pos)
                                                            if (pressedUrl == null) {
                                                                coroutineScope.launch {
                                                                    interactionSource.emit(press)
                                                                }
                                                            }

                                                            val release = tryAwaitRelease()

                                                            if (pressedUrl == null) {
                                                                coroutineScope.launch {
                                                                    if (release) {
                                                                        interactionSource.emit(androidx.compose.foundation.interaction.PressInteraction.Release(press))
                                                                    } else {
                                                                        interactionSource.emit(androidx.compose.foundation.interaction.PressInteraction.Cancel(press))
                                                                    }
                                                                }
                                                            }
                                                            pressedUrl = null
                                                        },
                                                        onLongPress = { pos ->
                                                            textLayoutResult?.let { layoutResult ->
                                                                val offset = layoutResult.getOffsetForPosition(pos)
                                                                val urlAnnotation = currentAnnotatedContent.getStringAnnotations(tag = "URL", start = offset, end = offset).firstOrNull()
                                                                if (urlAnnotation != null) {
                                                                    currentOnLinkLongClick(urlAnnotation.item)
                                                                } else {
                                                                    currentOnLongClick(currentMessage)
                                                                }
                                                            } ?: currentOnLongClick(currentMessage)
                                                        },
                                                        onTap = { pos ->
                                                            textLayoutResult?.let { layoutResult ->
                                                                val offset = layoutResult.getOffsetForPosition(pos)
                                                                var handled = false
                                                                currentAnnotatedContent.getStringAnnotations(tag = "mention", start = offset, end = offset)
                                                                    .firstOrNull()?.let { annotation ->
                                                                        annotation.item.toIntOrNull()?.let { userId ->
                                                                            currentOnUserClick(userId)
                                                                            handled = true
                                                                        }
                                                                    }
                                                                if (!handled) {
                                                                    currentAnnotatedContent.getStringAnnotations(tag = "channel_ref", start = offset, end = offset)
                                                                        .firstOrNull()?.let { annotation ->
                                                                            annotation.item.toIntOrNull()?.let { chId ->
                                                                                currentOnChannelClick(chId)
                                                                                handled = true
                                                                            }
                                                                        }
                                                                }
                                                                if (!handled) {
                                                                    currentAnnotatedContent.getStringAnnotations(tag = "URL", start = offset, end = offset)
                                                                        .firstOrNull()?.let { annotation ->
                                                                            try {
                                                                                context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, annotation.item.toUri()))
                                                                            } catch (e: Exception) {}
                                                                            handled = true
                                                                        }
                                                                }
                                                            }
                                                        }
                                                    )
                                                }
                                        )
                                    }
                                }
                                is MessageHtmlUtils.MessageBlock.CodeBlock -> {
                                    val codeScrollState = rememberScrollState()
                                    var copied by remember { mutableStateOf(false) }
                                    LaunchedEffect(copied) {
                                        if (copied) {
                                            delay(1500)
                                            copied = false
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(codeBlockBgColor)
                                            .border(
                                                width = 1.dp,
                                                color = codeBlockBorderColor,
                                                shape = RoundedCornerShape(8.dp)
                                            )
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .pointerInput(codeScrollState) {
                                                    awaitEachGesture {
                                                        val down = awaitFirstDown(requireUnconsumed = false)
                                                        val startPos = down.position
                                                        var lockedHorizontal = false
                                                        var lockedVertical = false
                                                        while (true) {
                                                            val event = awaitPointerEvent(PointerEventPass.Main)
                                                            val active = event.changes.firstOrNull { it.id == down.id } ?: break
                                                            if (!active.pressed) break
                                                            if (!lockedHorizontal && !lockedVertical) {
                                                                val dx = abs(active.position.x - startPos.x)
                                                                val dy = abs(active.position.y - startPos.y)
                                                                if (dx > viewConfiguration.touchSlop || dy > viewConfiguration.touchSlop) {
                                                                    if (dx > dy) lockedHorizontal = true else lockedVertical = true
                                                                }
                                                            }
                                                            if (lockedHorizontal && codeScrollState.maxValue > 0 && !active.isConsumed) {
                                                                active.consume()
                                                            }
                                                        }
                                                    }
                                                }
                                                .horizontalScroll(codeScrollState)
                                                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 40.dp)
                                        ) {
                                            Text(
                                                text = block.code,
                                                color = textPrimary,
                                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                                fontSize = 13.sp,
                                                lineHeight = 19.sp,
                                                softWrap = false
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(6.dp)
                                                .size(26.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(codeBlockBgColor.copy(alpha = 0.85f))
                                                .clickable {
                                                    val clipboard = requireNotNull(context.getSystemService<ClipboardManager>())
                                                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("code", block.code))
                                                    copied = true
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                                                contentDescription = if (copied) "Copied" else "Copy code",
                                                tint = if (copied) accentColor else textMuted,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }
                                }
                            }
                        }
                    }
                }

                // edited indicator
                if (message.editedAt != null) {
                    Text(
                        text = "(edited)",
                        color = textMuted,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }

                // media & File attachments: display photos/audios inline or generic chips
                if (message.files.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    message.files.forEach { file ->
                        val extension = file.originalName?.substringAfterLast('.', "")?.lowercase() ?: ""
                        val mimeType = file.mimeType?.lowercase() ?: ""
                        val isImage = mimeType.startsWith("image/") || extension in listOf("png", "jpg", "jpeg", "webp", "gif")
                        val isVideo = mimeType.startsWith("video/") || extension in listOf("mp4", "mkv", "mov", "webm", "avi")
                        val targetModifier = if (fullscreenMediaId == file.id) thumbnailModifier else Modifier
                        val isAudio = mimeType.startsWith("audio/") || extension in listOf("m4a", "mp3", "wav", "aac", "ogg")

                        when {
                            isImage && file.name != null -> {
                                val imageUrl = com.sharkord.android.data.network.SharkordClient.getFileUrl(file) ?: ""
                                val imageState = rememberAsyncImageState(imageUrl)
                                Box(
                                    modifier = Modifier
                                        .padding(top = 4.dp)
                                        .width(240.dp)
                                        .height(160.dp)
                                        .then(targetModifier)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(SharkordTheme.colors.cardColor)
                                        .combinedClickable(
                                            onClick = { onMediaClick(file) },
                                            onLongClick = { onMediaLongClick(file) }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    when (imageState) {
                                        is AsyncImageState.Success -> Image(
                                            painter = imageState.painter,
                                            contentDescription = file.displayName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        is AsyncImageState.Loading -> CircularProgressIndicator(
                                            color = SharkordTheme.colors.accentColor,
                                            modifier = Modifier.size(28.dp),
                                            strokeWidth = 2.dp
                                        )
                                        else -> Text(
                                            text = "🖼️",
                                            fontSize = 24.sp
                                        )
                                    }
                                }
                            }
                            isVideo && file.name != null -> {
                                val videoUrl = com.sharkord.android.data.network.SharkordClient.getFileUrl(file) ?: ""
                                val thumbnailState = rememberVideoThumbnailState(videoUrl)
                                var isPlayingInline by remember(message.id, file.id) { mutableStateOf(false) }
                                val isOverlayActive = fullscreenMediaId == file.id

                                // After leaving the post, only this composed row keeps the player.
                                // A fresh row must not restart a video that has already been released.
                                var playedInViewer by remember(message.id, file.id, viewerOpen) { mutableStateOf(false) }
                                val selectedForPlayback = isOverlayActive ||
                                    (viewerVideo?.messageId == message.id && viewerVideo.file.id == file.id)
                                LaunchedEffect(message.id, file.id, selectedForPlayback, viewerVideo != null) {
                                    if (selectedForPlayback) {
                                        playedInViewer = true
                                        isPlayingInline = true
                                    } else if (playedInViewer && viewerVideo != null) {
                                        // Selecting a different video ends the previous handoff.
                                        playedInViewer = false
                                        isPlayingInline = false
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .padding(top = 4.dp)
                                        .width(240.dp)
                                        .height(160.dp)
                                        .then(targetModifier)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.Black)
                                        .then(
                                            if (!isPlayingInline) {
                                                Modifier.combinedClickable(
                                                    onClick = { onMediaClick(file) },
                                                    onLongClick = { onMediaLongClick(file) }
                                                )
                                            } else {
                                                Modifier
                                            }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isPlayingInline) {
                                        CustomVideoPlayer(
                                            videoUrl = videoUrl,
                                            autoPlay = true,
                                            isOverlayActive = isOverlayActive,
                                            onFullscreenClick = { onMediaClick(file) },
                                            onReturnToThumbnail = { isPlayingInline = false },
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        when (thumbnailState) {
                                            is AsyncImageState.Success -> {
                                                Image(
                                                    painter = thumbnailState.painter,
                                                    contentDescription = file.displayName,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                            is AsyncImageState.Loading -> {
                                                CircularProgressIndicator(
                                                    color = SharkordTheme.colors.accentColor,
                                                    modifier = Modifier.size(28.dp),
                                                    strokeWidth = 2.dp
                                                )
                                            }
                                            else -> {
                                                // fallback background or nothing
                                            }
                                        }

                                        // The play button starts inline playback. The surrounding thumbnail opens the viewer.
                                        Box(
                                            modifier = Modifier
                                                .size(50.dp)
                                                .clip(CircleShape)
                                                .background(Color.Black.copy(alpha = 0.55f))
                                                .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                                                .clickable { isPlayingInline = true },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.PlayArrow,
                                                contentDescription = "Play",
                                                tint = Color.White,
                                                modifier = Modifier.size(28.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            isAudio && file.name != null -> {
                                val audioUrl = com.sharkord.android.data.network.SharkordClient.getFileUrl(file) ?: ""
                                AudioPlayer(
                                    audioUrl = audioUrl,
                                    fileName = file.displayName,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                            else -> {
                                val fileIcon = getFileIcon(file.displayName, file.mimeType)
                                Row(
                                    modifier = Modifier
                                        .padding(top = 4.dp)
                                        .background(
                                            SharkordTheme.colors.cardColor,
                                            RoundedCornerShape(6.dp)
                                        )
                                        .clip(RoundedCornerShape(6.dp))
                                        .combinedClickable(
                                            onClick = { onMediaClick(file) },
                                            onLongClick = { onMediaLongClick(file) }
                                        )
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = fileIcon,
                                        fontSize = 14.sp
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = file.displayName,
                                        color = Color(0xFF5B9BD5),
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    }
                }

                if (!SharkordClient.session.disableEmbeds) {
                    var hiddenEmbedKeys by remember(message.id) {
                        mutableStateOf(SharkordClient.session.getHiddenEmbeds())
                    }
                    var isEmbedsExpanded by remember(message.id) {
                        mutableStateOf(
                            SharkordClient.session.alwaysShowAllEmbeds ||
                                SharkordClient.session.getExpandedEmbedMessages().contains(message.id.toString())
                        )
                    }

                    val indexedEmbeds = remember(message.id, message.metadata, parsedNodes, hiddenEmbedKeys) {
                        val serverMetas = message.metadata.orEmpty()
                        val serverByUrl = serverMetas.associateBy { normalizeComparableUrl(it.url) }
                        val linkUrls = collectMessageLinkUrls(parsedNodes)

                        val combined = LinkedHashMap<String, com.sharkord.android.data.model.MessageMetadata>()

                        // First honor server metadata entries in order
                        serverMetas.forEachIndexed { idx, meta ->
                            val norm = normalizeComparableUrl(meta.url)
                            val embedKey = "${message.id}:${norm.ifBlank { idx.toString() }}"
                            if (embedKey !in combined) {
                                combined[embedKey] = meta
                            }
                        }

                        // Ensure YouTube links always get a preview card with thumbnail, and also
                        // allow other links without server metadata to be enriched client-side.
                        for (href in linkUrls) {
                            val norm = normalizeComparableUrl(href)
                            val embedKey = "${message.id}:$norm"
                            val videoId = extractYoutubeVideoId(href)
                            val existing = combined[embedKey] ?: serverByUrl[norm]
                            if (videoId != null) {
                                val ytThumb = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
                                if (existing == null) {
                                    combined[embedKey] = com.sharkord.android.data.model.MessageMetadata(
                                        kind = "open_graph",
                                        url = href,
                                        title = "YouTube",
                                        siteName = "YouTube",
                                        mediaType = "video",
                                        images = listOf(ytThumb)
                                    )
                                } else if (existing.previewImageUrl == null || existing.previewImageUrl?.contains("yt_1200", ignoreCase = true) == true) {
                                    combined[embedKey] = existing.copy(
                                        mediaType = "video",
                                        images = listOf(ytThumb)
                                    )
                                }
                            } else if (existing == null && embedKey !in combined) {
                                combined[embedKey] = com.sharkord.android.data.model.MessageMetadata(
                                    kind = "fallback",
                                    url = href
                                )
                            }
                        }

                        combined.entries
                            .map { it.key to it.value }
                            .filter { (embedKey, meta) -> embedKey !in hiddenEmbedKeys && (meta.shouldShowPreview() || meta.needsEnrichment()) }
                    }

                    val shownEmbeds = if (isEmbedsExpanded) indexedEmbeds else indexedEmbeds.take(1)
                    val collapsedCount = indexedEmbeds.size - shownEmbeds.size

                    val previews = shownEmbeds.mapNotNull { (embedKey, rawMeta) ->
                        key(embedKey) {
                            var meta by remember(rawMeta) {
                                mutableStateOf(LinkPreviewEnricher.peekCached(rawMeta))
                            }
                            LaunchedEffect(rawMeta) {
                                if (rawMeta.needsEnrichment()) {
                                    meta = LinkPreviewEnricher.enrichIfNeeded(rawMeta)
                                }
                            }
                            if (meta.shouldShowPreview()) embedKey to meta else null
                        }
                    }

                    AnimatedPreviews(previews) { embedKey, meta ->
                        val youtubeVideoId = extractYoutubeVideoId(meta.url)
                        val youtubeFallbackThumb = youtubeVideoId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
                        val openGraphImageUrl = if (youtubeVideoId != null) {
                            meta.previewImageUrl
                                ?.takeIf { it.isNotBlank() && !it.contains("yt_1200", ignoreCase = true) }
                                ?: youtubeFallbackThumb
                        } else {
                            meta.previewImageUrl
                        }
                        val hasTextContent = !meta.title.isNullOrBlank() || !meta.description.isNullOrBlank() || !meta.siteName.isNullOrBlank()
                        val isImageOnlyPreview = youtubeVideoId == null && (meta.kind == "media" || (meta.kind == "open_graph" && !hasTextContent))

                        if (isImageOnlyPreview) {
                            val targetUrl = if (meta.kind == "media") meta.url else (openGraphImageUrl ?: meta.url)
                            val imageUrl = resolvePreviewAssetUrl(
                                rawUrl = targetUrl,
                                pageUrl = meta.url,
                                serverFallbackBase = SharkordClient.currentServerUrl,
                                preferServerBaseForRootRelative = true
                            ) ?: targetUrl
                            val imageState = rememberAsyncImageState(imageUrl)

                            Box(
                                modifier = Modifier
                                    .padding(top = 4.dp)
                                    .width(240.dp)
                                    .height(160.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(SharkordTheme.colors.cardColor)
                                    .combinedClickable(
                                        onClick = {
                                            try {
                                                context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, meta.url.toUri()))
                                            } catch (e: Exception) {}
                                        },
                                        onLongClick = { onLongClick(message) }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                when (imageState) {
                                    is AsyncImageState.Success -> Image(
                                        painter = imageState.painter,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    is AsyncImageState.Loading -> CircularProgressIndicator(
                                        color = SharkordTheme.colors.accentColor,
                                        modifier = Modifier.size(28.dp),
                                        strokeWidth = 2.dp
                                    )
                                    else -> Text(text = "🖼️", fontSize = 24.sp)
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp)
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.55f))
                                        .clickable {
                                            SharkordClient.session.addHiddenEmbed(embedKey)
                                            hiddenEmbedKeys = hiddenEmbedKeys + embedKey
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = stringResource(R.string.common_hideEmbed),
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        } else {
                            val headerLabel = meta.siteName?.takeIf { it.isNotBlank() } ?: meta.domainName
                            val resolvedFaviconUrl = resolvePreviewAssetUrl(
                                rawUrl = meta.previewFaviconUrl,
                                pageUrl = meta.url,
                                serverFallbackBase = SharkordClient.currentServerUrl,
                                preferServerBaseForRootRelative = true
                            )
                            val resolvedImageUrl = resolvePreviewAssetUrl(
                                rawUrl = openGraphImageUrl,
                                pageUrl = meta.url,
                                serverFallbackBase = SharkordClient.currentServerUrl,
                                preferServerBaseForRootRelative = true
                            )
                            val isVideoEmbed = youtubeVideoId != null ||
                                meta.mediaType == "video" ||
                                !meta.videos.isNullOrEmpty() ||
                                meta.domainName == "vimeo.com"

                            // Compact uniform horizontal card: text on the left, fixed square thumbnail on the right.
                            Box(
                                modifier = Modifier
                                    .padding(top = 4.dp)
                                    .fillMaxWidth(0.92f)
                                    .height(92.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(SharkordTheme.colors.cardColor)
                                    .border(
                                        width = 1.dp,
                                        color = SharkordTheme.colors.foregroundText.copy(alpha = 0.08f),
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .combinedClickable(
                                        onClick = {
                                            try {
                                                context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, meta.url.toUri()))
                                            } catch (e: Exception) {}
                                        },
                                        onLongClick = { onLongClick(message) }
                                    )
                            ) {
                                Row(modifier = Modifier.fillMaxSize()) {
                                    // Left: favicon/site header, title, and subtitle
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            val faviconState = if (!resolvedFaviconUrl.isNullOrBlank()) {
                                                rememberAsyncImageState(resolvedFaviconUrl)
                                            } else null
                                            if (faviconState is AsyncImageState.Success) {
                                                Image(
                                                    painter = faviconState.painter,
                                                    contentDescription = null,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier
                                                        .size(13.dp)
                                                        .clip(CircleShape)
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Default.Language,
                                                    contentDescription = null,
                                                    tint = textMuted,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                            Text(
                                                text = headerLabel ?: meta.url,
                                                color = textSecondary,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                                contentDescription = null,
                                                tint = textMuted,
                                                modifier = Modifier.size(11.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(3.dp))
                                        val titleText = meta.title?.takeIf { it.isNotBlank() } ?: headerLabel ?: meta.url
                                        Text(
                                            text = titleText,
                                            color = textPrimary,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            lineHeight = 17.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val detailText = meta.description?.takeIf { it.isNotBlank() }
                                            ?: meta.domainName?.takeIf {
                                                !it.equals(headerLabel, ignoreCase = true) &&
                                                    !it.equals(titleText, ignoreCase = true)
                                            }
                                        if (!detailText.isNullOrBlank()) {
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = detailText,
                                                color = textSecondary,
                                                fontSize = 11.5.sp,
                                                lineHeight = 15.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    // Right: fixed square thumbnail occupying the full card height
                                    Box(
                                        modifier = Modifier
                                            .size(92.dp)
                                            .background(SharkordTheme.colors.bgColor),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (!resolvedImageUrl.isNullOrBlank()) {
                                            val primaryImageState = rememberAsyncImageState(resolvedImageUrl)
                                            val fallbackImageState = if (
                                                primaryImageState is AsyncImageState.Failure &&
                                                !youtubeFallbackThumb.isNullOrBlank() &&
                                                resolvedImageUrl != youtubeFallbackThumb
                                            ) {
                                                rememberAsyncImageState(youtubeFallbackThumb)
                                            } else null
                                            val imageState = fallbackImageState ?: primaryImageState
                                            when (imageState) {
                                                is AsyncImageState.Success -> {
                                                    Image(
                                                        painter = imageState.painter,
                                                        contentDescription = meta.title ?: headerLabel,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                    if (isVideoEmbed) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(34.dp)
                                                                .clip(CircleShape)
                                                                .background(Color.Black.copy(alpha = 0.6f))
                                                                .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.PlayArrow,
                                                                contentDescription = "Open video",
                                                                tint = Color.White,
                                                                modifier = Modifier.size(20.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                                is AsyncImageState.Loading -> CircularProgressIndicator(
                                                    color = SharkordTheme.colors.accentColor,
                                                    modifier = Modifier.size(20.dp),
                                                    strokeWidth = 2.dp
                                                )
                                                else -> Icon(
                                                    imageVector = Icons.Default.Language,
                                                    contentDescription = null,
                                                    tint = textMuted.copy(alpha = 0.45f),
                                                    modifier = Modifier.size(28.dp)
                                                )
                                            }
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.Language,
                                                contentDescription = null,
                                                tint = textMuted.copy(alpha = 0.45f),
                                                modifier = Modifier.size(28.dp)
                                            )
                                        }
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp)
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.55f))
                                        .clickable {
                                            SharkordClient.session.addHiddenEmbed(embedKey)
                                            hiddenEmbedKeys = hiddenEmbedKeys + embedKey
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = stringResource(R.string.common_hideEmbed),
                                        tint = Color.White,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (collapsedCount > 0) {
                        Text(
                            text = stringResource(R.string.common_showMoreEmbeds, collapsedCount),
                            color = SharkordTheme.colors.accentColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .clickable {
                                    SharkordClient.session.addExpandedEmbedMessage(message.id.toString())
                                    isEmbedsExpanded = true
                                }
                        )
                    }
                }

                if (message.reactions.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))

                    val grouped = remember(message.reactions) {
                        message.reactions.groupBy { it.file?.name ?: it.emoji ?: "" }
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        grouped.forEach { (key, groupList) ->
                            key(key) {
                                val firstReaction = groupList.first()
                                val count = groupList.size
                                val hasReacted = groupList.any { it.userId == ownUserId }
                                val emojiCode = firstReaction.emoji ?: ""

                                val chipBg = if (hasReacted) SharkordTheme.colors.accentColor.copy(alpha = 0.15f) else SharkordTheme.colors.cardColor
                                val chipBorder = if (hasReacted) SharkordTheme.colors.accentColor.copy(alpha = 0.8f) else Color.Transparent

                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(chipBg)
                                        .border(1.dp, chipBorder, RoundedCornerShape(8.dp))
                                        .clickable { onReactionClick(message.id, emojiCode) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (firstReaction.file != null && firstReaction.file.name != null) {
                                        val customEmojiUrl = com.sharkord.android.data.network.SharkordClient.getFileUrl(firstReaction.file)
                                        val emojiPainter = rememberAsyncImagePainter(customEmojiUrl)
                                        if (emojiPainter != null) {
                                            Image(
                                                painter = emojiPainter,
                                                contentDescription = emojiCode,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        } else {
                                            Text(
                                                text = EmojiMapper.map(emojiCode),
                                                color = textPrimary,
                                                fontSize = 12.sp
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = EmojiMapper.map(emojiCode),
                                            color = textPrimary,
                                            fontSize = 14.sp
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = count.toString(),
                                        color = if (hasReacted) SharkordTheme.colors.accentColor else textSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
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



// helpers

@Composable
private fun AnimatedPreviews(
    previews: List<Pair<String, MessageMetadata>>,
    render: @Composable (String, MessageMetadata) -> Unit
) {
    AnimatedContent(
        targetState = previews,
        modifier = Modifier.fillMaxWidth(),
        transitionSpec = {
            (fadeIn(tween(180)) togetherWith fadeOut(tween(120)))
                .using(SizeTransform { _, _ -> tween(220) })
        },
        label = "Link previews"
    ) { visible ->
        if (visible.isNotEmpty()) {
            Column {
                Spacer(modifier = Modifier.height(6.dp))
                visible.forEach { (id, meta) -> key(id) { render(id, meta) } }
            }
        } else {
            Spacer(Modifier.height(0.dp))
        }
    }
}

private fun formatTimestamp(epochMs: Long): String {
    val now = System.currentTimeMillis()
    val diffMs = now - epochMs
    return when {
        diffMs < TimeUnit.MINUTES.toMillis(1) -> "Just now"
        diffMs < TimeUnit.HOURS.toMillis(1) -> "${TimeUnit.MILLISECONDS.toMinutes(diffMs)}m ago"
        diffMs < TimeUnit.HOURS.toMillis(12) -> {
            SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(epochMs))
        }
        diffMs < TimeUnit.DAYS.toMillis(7) -> {
            SimpleDateFormat("EEE h:mm a", Locale.getDefault()).format(Date(epochMs))
        }
        else -> SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(epochMs))
    }
}

private fun getFileIcon(fileName: String, mimeType: String?): String {
    val extension = fileName.substringAfterLast('.', "").lowercase()
    val mime = mimeType?.lowercase() ?: ""
    return when {
        mime.startsWith("image/") || extension in listOf("png", "jpg", "jpeg", "webp", "gif", "svg") -> "🖼️"
        mime.startsWith("audio/") || extension in listOf("mp3", "wav", "m4a", "aac", "ogg", "flac") -> "🎵"
        mime.startsWith("video/") || extension in listOf("mp4", "mkv", "avi", "mov", "webm") -> "🎥"
        mime.startsWith("text/") || extension in listOf("txt", "log", "md", "csv") -> "📄"
        extension == "pdf" -> "📕"
        extension in listOf("zip", "rar", "tar", "gz", "7z") -> "📦"
        extension in listOf("doc", "docx", "odt") -> "📘"
        extension in listOf("xls", "xlsx", "ods") -> "📗"
        extension in listOf("ppt", "pptx", "odp") -> "📙"
        extension in listOf("js", "ts", "kt", "java", "py", "cpp", "c", "html", "css", "json", "xml", "gradle") -> "💻"
        else -> "📎"
    }
}

// returns initials from a display name, mirroring the web app's getInitialsFromName():
// single-word names -> first letter; multi-word -> first letter of first two words
private fun getInitials(name: String): String {
    val words = name.trim().split(" ").filter { it.isNotEmpty() }
    return when {
        words.isEmpty() -> "?"
        words.size == 1 -> words[0].take(1).uppercase()
        else -> (words[0].take(1) + words[1].take(1)).uppercase()
    }
}

// stable deterministic background color for a user's avatar based on their name
@androidx.compose.runtime.Composable
private fun getUsernameColor(name: String): Color {
    val isLight = com.sharkord.android.ui.theme.SharkordTheme.colors.isLight
    val palette = if (isLight) {
        listOf(
            Color(0xFF3B48D9), // darker blurple
            Color(0xFF2E8B57), // sea green
            Color(0xFFD4AC0D), // dark yellow
            Color(0xFFC2185B), // dark fuchsia
            Color(0xFFC0392B), // dark red
            Color(0xFF1E8449), // darker green
            Color(0xFF117A65), // dark teal
            Color(0xFF7D3C98), // dark purple
            Color(0xFFBA4A00), // dark orange
            Color(0xFF2471A3), // dark blue
        )
    } else {
        listOf(
            com.sharkord.android.ui.theme.SharkordTheme.colors.accentColor, // Discord blurple
            Color(0xFF57F287), // green
            Color(0xFFFEE75C), // yellow
            Color(0xFFEB459E), // fuchsia
            Color(0xFFED4245), // red
            Color(0xFF3BA55C), // dark green
            Color(0xFF1ABC9C), // teal
            Color(0xFF9B59B6), // purple
            Color(0xFFE67E22), // orange
            Color(0xFF2980B9), // blue
        )
    }
    val index = Math.abs(name.hashCode()) % palette.size
    return palette[index]
}
