package com.sharkord.android.ui.home.components

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sharkord.android.R
import com.sharkord.android.data.model.Emoji
import com.sharkord.android.data.network.SharkordClient
import com.sharkord.android.ui.components.rememberAsyncImagePainter
import com.sharkord.android.ui.emojipicker.presentation.EmojiPickerColors
import com.sharkord.android.ui.home.components.chat.RecentEmojiPrefs

@Composable
fun CustomEmojiPickerContent(
    customEmojis: List<Emoji>,
    colors: EmojiPickerColors,
    onEmojiSelected: (Emoji) -> Unit
) {
    val context = LocalContext.current
    val searchQuery = remember { TextFieldState() }
    var recentNames by remember { mutableStateOf(RecentEmojiPrefs.getRecentCustomEmojiNames(context)) }

    if (customEmojis.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = ":(",
                color = colors.textColor.copy(alpha = 0.6f),
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(id = R.string.common_noCustomEmojis),
                color = colors.textColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(id = R.string.common_serverAdminsCanUpload),
                color = colors.textColor.copy(alpha = 0.5f),
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    val trimmedQuery = searchQuery.text.toString().trim()
    val filteredEmojis = remember(customEmojis, trimmedQuery) {
        if (trimmedQuery.isEmpty()) {
            customEmojis
        } else {
            customEmojis.filter { it.name.contains(trimmedQuery, ignoreCase = true) }
        }
    }
    val recentEmojis = remember(recentNames, customEmojis, trimmedQuery) {
        if (trimmedQuery.isEmpty()) {
            RecentEmojiPrefs.resolveRecentCustomEmojis(recentNames, customEmojis)
        } else {
            emptyList()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.backgroundColor)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        // Search bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(colors.searchBarBackgroundColor)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                tint = colors.searchBarIconTint,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (searchQuery.text.isEmpty()) {
                    Text(
                        text = stringResource(id = R.string.settings_searchEmojisPlaceholder),
                        color = colors.searchBarIconTint,
                        fontSize = 13.sp
                    )
                }
                BasicTextField(
                    state = searchQuery,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = TextStyle(
                        color = colors.searchBarTextColor,
                        fontSize = 13.sp
                    ),
                    cursorBrush = SolidColor(colors.activeCategoryTint),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (searchQuery.text.isNotEmpty()) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Clear",
                    tint = colors.searchBarIconTint,
                    modifier = Modifier
                        .size(16.dp)
                        .clickable { searchQuery.clearText() }
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (filteredEmojis.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(id = R.string.settings_noEmojisFound),
                    color = colors.textColor.copy(alpha = 0.6f),
                    fontSize = 13.sp
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(8),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (recentEmojis.isNotEmpty()) {
                    item(key = "header_recent", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = stringResource(id = R.string.category_recent),
                            color = colors.textColor.copy(alpha = 0.7f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                        )
                    }
                    items(
                        items = recentEmojis,
                        key = { "recent_${it.id}" }
                    ) { emoji ->
                        CustomEmojiGridTile(
                            emoji = emoji,
                            onClick = {
                                recentNames = RecentEmojiPrefs.recordRecentCustomEmoji(context, emoji.name)
                                onEmojiSelected(emoji)
                            }
                        )
                    }
                }

                item(key = "header_server", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        text = stringResource(id = R.string.common_serverEmojis, filteredEmojis.size),
                        color = colors.textColor.copy(alpha = 0.7f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(
                            top = if (recentEmojis.isNotEmpty()) 6.dp else 2.dp,
                            bottom = 2.dp
                        )
                    )
                }

                items(
                    items = filteredEmojis,
                    key = { "server_${it.id}" }
                ) { emoji ->
                    CustomEmojiGridTile(
                        emoji = emoji,
                        onClick = {
                            recentNames = RecentEmojiPrefs.recordRecentCustomEmoji(context, emoji.name)
                            onEmojiSelected(emoji)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CustomEmojiGridTile(
    emoji: Emoji,
    onClick: () -> Unit
) {
    val customUrl = SharkordClient.getFileUrl(emoji.file)
    val painter = rememberAsyncImagePainter(customUrl)

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(4.dp),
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
}
