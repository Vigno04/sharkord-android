package com.sharkord.android.ui.home.components

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import androidx.core.graphics.*
import com.sharkord.android.R
import com.sharkord.android.data.model.*
import com.sharkord.android.ui.components.*
import com.sharkord.android.ui.theme.*

// bottom sheet displaying the directory/list of members in the server
// this slides up to show a scrollable list of everyone hanging out on the server!
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MembersBottomSheet(
    users: List<User>,
    ownUserId: Int,
    onDismissRequest: () -> Unit,
    onMessageClick: (Int) -> Unit
) {
    val colors = SharkordTheme.colors
    val bgColor = colors.bgColor
    val cardColor = colors.cardColor
    val primaryText = colors.primaryText
    val foregroundText = colors.foregroundText

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val topPadding = LocalWindowInfo.current.containerDpSize.height * 0.15f

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = bgColor,
        contentColor = primaryText,
        modifier = Modifier
            // Apply side insets before the width limit so a centered sheet keeps its full
            // width when the navigation bar and display cutout already lie outside it.
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            // Removed fillMaxHeight to prevent detaching from bottom. On the sheet itself,
            // fillMaxHeight(0.85f) left a 15% gap below it. Top padding puts that space
            // above the sheet so the handle, content and bottom inset share the lower 85%.
            .padding(top = topPadding)
            // Count this padding toward the top inset so the handle and content move
            // with the sheet during a drag. Material 3 still handles the bottom inset.
            .consumeWindowInsets(PaddingValues(top = topPadding))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(id = R.string.common_members),
                    color = foregroundText,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${users.size} members",
                    color = primaryText.copy(alpha = 0.6f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = foregroundText.copy(alpha = 0.1f))

            if (users.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Wow, so empty. So many friends",
                        color = primaryText.copy(alpha = 0.6f),
                        fontSize = 14.sp
                    )
                }
            } else {
                val nestedScrollConnection = androidx.compose.runtime.remember {
                    object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
                        override fun onPostScroll(
                            consumed: androidx.compose.ui.geometry.Offset,
                            available: androidx.compose.ui.geometry.Offset,
                            source: androidx.compose.ui.input.nestedscroll.NestedScrollSource
                        ): androidx.compose.ui.geometry.Offset {
                            return if (available.y < 0) {
                                androidx.compose.ui.geometry.Offset(0f, available.y)
                            } else {
                                androidx.compose.ui.geometry.Offset.Zero
                            }
                        }

                        override suspend fun onPostFling(
                            consumed: androidx.compose.ui.unit.Velocity,
                            available: androidx.compose.ui.unit.Velocity
                        ): androidx.compose.ui.unit.Velocity {
                            return if (available.y < 0) {
                                androidx.compose.ui.unit.Velocity(0f, available.y)
                            } else {
                                androidx.compose.ui.unit.Velocity.Zero
                            }
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .nestedScroll(nestedScrollConnection),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(users) { user ->
                        val bannerColor = androidx.compose.runtime.remember(user.bannerColor) {
                            runCatching { user.bannerColor?.let { Color(it.toColorInt()) } }
                                .getOrNull() ?: Color.Transparent
                        }

                        val itemBgColor =
                            if (bannerColor != Color.Transparent) bannerColor.copy(alpha = 0.15f) else cardColor

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(itemBgColor)
                                .clickable {
                                    if (user.id != ownUserId) {
                                        onMessageClick(user.id)
                                    }
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // left accent bar for banner color
                            if (bannerColor != Color.Transparent) {
                                Box(
                                    modifier = Modifier
                                        .height(32.dp)
                                        .width(4.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(bannerColor)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }

                            val avatarUrl =
                                com.sharkord.android.data.network.SharkordClient.getFileUrl(user.avatar)
                            val avatarPainter =
                                rememberAsyncImagePainter(avatarUrl, fallbackResourceId = null)

                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(SharkordTheme.colors.cardColor),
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
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(16.dp))

                            Column {
                                Text(
                                    text = user.name,
                                    color = foregroundText,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (user.id == ownUserId) {
                                    Text(
                                        text = stringResource(id = R.string.common_you),
                                        color = SharkordTheme.colors.primaryText.copy(alpha = 0.6f),
                                        fontSize = 12.sp
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.weight(1f))
                            if (user.id != ownUserId) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(SharkordTheme.colors.accentColor.copy(alpha = 0.15f))
                                        .clickable { onMessageClick(user.id) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    androidx.compose.material3.Icon(
                                        imageVector = androidx.compose.material.icons.Icons.Default.Sms,
                                        contentDescription = "Message",
                                        tint = SharkordTheme.colors.accentColor,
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
