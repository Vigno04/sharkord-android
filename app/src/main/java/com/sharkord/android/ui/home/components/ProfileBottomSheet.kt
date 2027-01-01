package com.sharkord.android.ui.home.components

import com.sharkord.android.ui.theme.SharkordTheme
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.Block
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import com.sharkord.android.R
import com.sharkord.android.data.model.Role
import com.sharkord.android.data.model.User
import com.sharkord.android.data.network.SharkordClient
import java.text.SimpleDateFormat
import java.util.Date

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ProfileBottomSheet(
    currentUser: User?,
    userName: String,
    ownUserId: Int,
    serverName: String,
    serverId: String?,
    memberCount: Int,
    onDismissRequest: () -> Unit,
    onShowMembers: () -> Unit,
    onLogoutClick: () -> Unit,
    onNavigateToSettings: () -> Unit = {},
    roles: List<Role> = emptyList(),
    onChatPrivatelyClick: () -> Unit = {},
    hasManageUsers: Boolean = false,
    onKickClick: () -> Unit = {},
    onBanClick: () -> Unit = {}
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

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = bgColor,
        contentColor = primaryText,
        dragHandle = null // Remove default drag handle to allow banner to touch the top
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            // banner Section
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .background(
                        try {
                            currentUser?.bannerColor?.let { Color(it.toColorInt()) } ?: Color(0xFF2B2B2B)
                        } catch (e: Exception) {
                            cardColor
                        }
                    )
            ) {
                val bannerUrl = com.sharkord.android.data.network.SharkordClient.getFileUrl(currentUser?.banner)
                val bannerPainter = com.sharkord.android.ui.components.rememberAsyncImagePainter(bannerUrl)
                if (bannerPainter != null) {
                    Image(
                        painter = bannerPainter,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // profile Info Section
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // spacer for the overlapping avatar
                    Spacer(modifier = Modifier.height(56.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = userName,
                                color = foregroundText,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(id = R.string.settings_userIdLabel) + ": #" + ownUserId,
                                color = SharkordTheme.colors.primaryText.copy(alpha = 0.6f),
                                fontSize = 14.sp
                            )
                        }

                        if (hasManageUsers && currentUser?.id != ownUserId) {
                            Box {
                                var menuExpanded by remember { mutableStateOf(false) }
                                IconButton(onClick = { menuExpanded = true }) {
                                    Icon(Icons.Default.MoreVert, contentDescription = "More Options", tint = primaryText)
                                }
                                DropdownMenu(
                                    expanded = menuExpanded,
                                    onDismissRequest = { menuExpanded = false },
                                    modifier = Modifier.background(cardColor)
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.profile_kickUser), color = Color(0xFFEAB308)) },
                                        leadingIcon = { Icon(Icons.Default.PersonRemove, contentDescription = null, tint = Color(0xFFEAB308)) },
                                        onClick = {
                                            menuExpanded = false
                                            onKickClick()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.profile_banUser), color = Color(0xFFEF4444)) },
                                        leadingIcon = { Icon(Icons.Default.Block, contentDescription = null, tint = Color(0xFFEF4444)) },
                                        onClick = {
                                            menuExpanded = false
                                            onBanClick()
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = SharkordTheme.colors.foregroundText.copy(alpha = 0.1f))

                    if (!currentUser?.bio.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.settings_bioLabel),
                            color = SharkordTheme.colors.primaryText.copy(alpha = 0.6f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = currentUser.bio,
                            color = primaryText,
                            fontSize = 14.sp
                        )
                    }

                    val userRoles = currentUser?.roleIds?.mapNotNull { roleId -> roles.find { it.id == roleId } } ?: emptyList()
                    if (userRoles.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.settings_usersRolesCol),
                            color = SharkordTheme.colors.primaryText.copy(alpha = 0.6f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            userRoles.forEach { role ->
                                val roleColor = try {
                                    Color(role.color.toColorInt())
                                } catch (e: Exception) {
                                    SharkordTheme.colors.primaryText.copy(alpha = 0.6f)
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(cardColor)
                                        .border(1.dp, roleColor.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(roleColor))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(text = role.name, color = primaryText, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }

                    if (currentUser?.createdAt != null) {
                        Spacer(modifier = Modifier.height(16.dp))
                        val date = Date(currentUser.createdAt)
                        val formatter = SimpleDateFormat("MMM dd, yyyy", LocalLocale.current.platformLocale)
                        Text(
                            text = stringResource(R.string.common_memberSince, formatter.format(date)),
                            color = SharkordTheme.colors.primaryText.copy(alpha = 0.6f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Normal
                        )
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    if (currentUser?.id == ownUserId) {
                        Button(
                            onClick = { onNavigateToSettings() },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SharkordTheme.colors.accentColor.copy(alpha = 0.15f),
                                contentColor = SharkordTheme.colors.accentColor
                            ),
                            border = BorderStroke(1.dp, SharkordTheme.colors.accentColor.copy(alpha = 0.3f)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                                Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.settings_userSettingsTitle))
                            }
                        }
                        
                        Spacer(modifier = Modifier.height(8.dp))
                        
                        Button(
                            onClick = { onLogoutClick() },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFEF4444).copy(alpha = 0.15f),
                                contentColor = Color(0xFFEF4444)
                            ),
                            border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.3f)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                             Text(
                                 stringResource(id = R.string.sidebar_disconnect),
                                 modifier = Modifier.padding(vertical = 4.dp)
                             )
                        }
                    } else {
                        Button(
                            onClick = { onChatPrivatelyClick() },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SharkordTheme.colors.accentColor.copy(alpha = 0.15f),
                                contentColor = SharkordTheme.colors.accentColor
                            ),
                            border = BorderStroke(1.dp, SharkordTheme.colors.accentColor.copy(alpha = 0.3f)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.chat_chatPrivately))
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))
                }

                // overlapping Avatar
                val avatarUrl = com.sharkord.android.data.network.SharkordClient.getFileUrl(currentUser?.avatar)

                Box(
                    modifier = Modifier
                        .offset(y = (-40).dp)
                        .size(80.dp)
                        .clip(CircleShape)
                        .background(bgColor)
                        .border(4.dp, bgColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Box(modifier = Modifier.fillMaxSize().clip(CircleShape).background(SharkordTheme.colors.cardColor)) {
                        val avatarPainter = com.sharkord.android.ui.components.rememberAsyncImagePainter(avatarUrl)
                        if (avatarPainter != null) {
                            Image(
                                painter = avatarPainter,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            val fallbackPainter = com.sharkord.android.ui.components.rememberAsyncImagePainter(null)
                            if (fallbackPainter != null) {
                                Image(
                                    painter = fallbackPainter,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
