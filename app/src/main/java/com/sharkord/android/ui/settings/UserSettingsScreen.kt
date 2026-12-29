package com.sharkord.android.ui.settings

import com.sharkord.android.ui.theme.AppThemeManager
import com.sharkord.android.ui.theme.DEFAULT_THEME_COLOR_HEX
import com.sharkord.android.ui.theme.SharkordTheme
import com.sharkord.android.ui.theme.normalizeThemeColorHex
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.sharkord.android.R
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Image
import androidx.compose.foundation.Image
import com.sharkord.android.data.network.SharkordClient
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.webrtc.Camera1Enumerator
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraEnumerator
import org.webrtc.CameraEnumerationAndroid.CaptureFormat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserSettingsScreen(
    onBackClick: () -> Unit,
    onAccountDeleted: () -> Unit,
    viewModel: UserSettingsViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    val bgColor = SharkordTheme.colors.bgColor
    val cardColor = SharkordTheme.colors.cardColor
    val primaryText = SharkordTheme.colors.primaryText
    val foregroundText = SharkordTheme.colors.foregroundText
    val accentColor = SharkordTheme.colors.accentColor
    
    val tabs = listOf(
        R.string.settings_profileTab,
        R.string.settings_devicesTab,
        R.string.settings_passwordTab,
        R.string.settings_notificationsTab,
        R.string.settings_appSettingsTab,
        R.string.settings_infoTab
    )
    val pagerState = rememberPagerState(pageCount = { tabs.size })
    val coroutineScope = rememberCoroutineScope()

    // show toast for success/error messages
    LaunchedEffect(uiState.successMessage, uiState.error) {
        uiState.successMessage?.let {
            android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show()
            viewModel.clearMessages()
        }
        uiState.error?.let {
            android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show()
            viewModel.clearMessages()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.profile_user_settings_title), color = foregroundText, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = foregroundText)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = bgColor)
            )
        },
        containerColor = bgColor
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            val isInVoiceChannel by remember {
                if (com.sharkord.android.data.network.SharkordClient.isVoiceEngineInitialized) {
                    com.sharkord.android.data.network.SharkordClient.voiceEngine.isConnected
                } else {
                    kotlinx.coroutines.flow.MutableStateFlow(false)
                }
            }.collectAsState()

            androidx.compose.animation.AnimatedVisibility(
                visible = isInVoiceChannel && pagerState.currentPage == 1,
                enter = androidx.compose.animation.expandVertically() + androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.shrinkVertically() + androidx.compose.animation.fadeOut()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFE53935).copy(alpha = 0.16f))
                        .border(1.dp, Color(0xFFE53935).copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = androidx.compose.ui.Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.settings_voiceSettingsReenterNotice),
                        color = foregroundText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }

            val tabListState = androidx.compose.foundation.lazy.rememberLazyListState()
            LaunchedEffect(pagerState.currentPage) {
                tabListState.animateScrollToItem(pagerState.currentPage.coerceAtLeast(0))
            }

            LazyRow(
                state = tabListState,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(tabs.size) { index ->
                    val titleRes = tabs[index]
                    val isSelected = pagerState.currentPage == index
                    val pillBg by androidx.compose.animation.animateColorAsState(
                        targetValue = if (isSelected) accentColor else cardColor,
                        animationSpec = androidx.compose.animation.core.tween(200),
                        label = "userTabBg"
                    )
                    val pillText by androidx.compose.animation.animateColorAsState(
                        targetValue = if (isSelected) Color.White else primaryText.copy(alpha = 0.78f),
                        animationSpec = androidx.compose.animation.core.tween(200),
                        label = "userTabText"
                    )
                    val pillBorder by androidx.compose.animation.animateColorAsState(
                        targetValue = if (isSelected) accentColor else foregroundText.copy(alpha = 0.08f),
                        animationSpec = androidx.compose.animation.core.tween(200),
                        label = "userTabBorder"
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(pillBg)
                            .border(1.dp, pillBorder, RoundedCornerShape(20.dp))
                            .clickable {
                                coroutineScope.launch {
                                    pagerState.animateScrollToPage(index)
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(titleRes),
                            color = pillText,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    }
                }
            }
            HorizontalDivider(color = SharkordTheme.colors.foregroundText.copy(alpha = 0.07f))

            if (uiState.isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = accentColor)
                }
            } else {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    val scrollState = rememberScrollState()
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                            .verticalScroll(scrollState),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        when (page) {
                            0 -> ProfileTabContent(viewModel, cardColor, foregroundText, primaryText, accentColor, onAccountDeleted)
                            1 -> DevicesTabContent(viewModel, cardColor, foregroundText, primaryText, accentColor)
                            2 -> PasswordTabContent(viewModel, cardColor, foregroundText, primaryText, accentColor)
                            3 -> NotificationsTabContent(cardColor, foregroundText, primaryText, accentColor)
                            4 -> AppSettingsTabContent(viewModel, cardColor, foregroundText, primaryText, accentColor)
                            5 -> InfoTabContent(cardColor, foregroundText, primaryText, accentColor)
                        }
                    }
                }
            }
        }
    }
}

// helper for temporary file creation
fun createImageFile(context: Context): File {
    val timeStamp: String = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val storageDir: File? = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
    return File.createTempFile(
        "JPEG_${timeStamp}_",
        ".jpg",
        storageDir
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileTabContent(
    viewModel: UserSettingsViewModel,
    cardColor: Color, 
    foregroundText: Color, 
    primaryText: Color, 
    accentColor: Color,
    onAccountDeleted: () -> Unit
) {
    val name by viewModel.name.collectAsState()
    val bio by viewModel.bio.collectAsState()
    val bannerColor by viewModel.bannerColor.collectAsState()
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    
    var showAvatarPicker by remember { mutableStateOf(false) }
    var showBannerPicker by remember { mutableStateOf(false) }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let {
            if (showAvatarPicker) {
                viewModel.uploadAvatar(context, it)
                showAvatarPicker = false
            } else if (showBannerPicker) {
                viewModel.uploadBanner(context, it)
                showBannerPicker = false
            }
        }
    }
    
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success && cameraUri != null) {
            if (showAvatarPicker) {
                viewModel.uploadAvatar(context, cameraUri!!)
                showAvatarPicker = false
            } else if (showBannerPicker) {
                viewModel.uploadBanner(context, cameraUri!!)
                showBannerPicker = false
            }
        }
    }
    
    fun openCamera() {
        val file = createImageFile(context)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        cameraUri = uri
        cameraLauncher.launch(uri)
    }

    if (showAvatarPicker || showBannerPicker) {
        ModalBottomSheet(
            onDismissRequest = { 
                showAvatarPicker = false
                showBannerPicker = false
            },
            containerColor = cardColor
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(if (showAvatarPicker) "Update Avatar" else "Update Banner", color = foregroundText, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { openCamera() }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = null, tint = primaryText)
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(stringResource(R.string.settings_takePhoto), color = primaryText)
                }
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { galleryLauncher.launch("image/*") }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Image, contentDescription = null, tint = primaryText)
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(stringResource(R.string.settings_chooseFromGallery), color = primaryText)
                }
                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }

    SettingsSection(title = stringResource(com.sharkord.android.R.string.settings_userProfileGroup), cardColor = cardColor, foregroundText = foregroundText) {
        
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(SharkordTheme.colors.cardColor)
                    .clickable { showAvatarPicker = true },
                contentAlignment = Alignment.Center
            ) {
                val avatarUrl = SharkordClient.getFileUrl(uiState.user?.avatar)
                val avatarPainter = com.sharkord.android.ui.components.rememberAsyncImagePainter(avatarUrl)
                if (avatarPainter != null) {
                    Image(
                        painter = avatarPainter,
                        contentDescription = "Avatar",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(stringResource(R.string.settings_noAvatar), color = SharkordTheme.colors.primaryText.copy(alpha = 0.6f), fontSize = 10.sp)
                }
                Box(
                    modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = "Change Avatar", tint = SharkordTheme.colors.foregroundText)
                }
            }
            
            Spacer(modifier = Modifier.width(16.dp))
            
            Box(
                modifier = Modifier
                    .height(80.dp)
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        com.sharkord.android.utils.ColorUtils.parseColorOrNull(bannerColor) ?: SharkordTheme.colors.cardColor
                    )
                    .border(1.dp, SharkordTheme.colors.dividerColor, RoundedCornerShape(8.dp))
                    .clickable { showBannerPicker = true },
                contentAlignment = Alignment.Center
            ) {
                val bannerUrl = SharkordClient.getFileUrl(uiState.user?.banner)
                val bannerPainter = com.sharkord.android.ui.components.rememberAsyncImagePainter(bannerUrl)
                if (bannerPainter != null) {
                    Image(
                        painter = bannerPainter,
                        contentDescription = "Banner",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Image, contentDescription = "Change Banner", tint = SharkordTheme.colors.foregroundText)
                }
            }
        }
        
        Spacer(modifier = Modifier.height(24.dp))
        
        OutlinedTextField(
            value = name,
            onValueChange = { viewModel.name.value = it },
            label = { Text(stringResource(R.string.settings_displayNameLabel), color = primaryText) },
            modifier = Modifier.fillMaxWidth(),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                focusedTextColor = foregroundText,
                unfocusedTextColor = primaryText,
                focusedIndicatorColor = accentColor
            )
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = bio,
            onValueChange = { viewModel.bio.value = it },
            label = { Text(stringResource(R.string.settings_bioLabel), color = primaryText) },
            modifier = Modifier.fillMaxWidth(),
            minLines = 3,
            maxLines = 5,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                focusedTextColor = foregroundText,
                unfocusedTextColor = primaryText,
                focusedIndicatorColor = accentColor
            )
        )
        val colorPresets = listOf(
            "#F44336", "#E91E63", "#9C27B0", "#673AB7", "#3F51B5",
            "#2196F3", "#03A9F4", "#00BCD4", "#009688", "#4CAF50",
            "#8BC34A", "#CDDC39", "#FFEB3B", "#FFC107", "#FF9800",
            "#FF5722", "#795548", "#9E9E9E", "#607D8B", "#000000",
            "#FFFFFF", "#2B2B2B"
        )
        Text(stringResource(R.string.settings_bannerColorLabel), color = foregroundText, fontSize = 14.sp)
        Spacer(modifier = Modifier.height(8.dp))
        LazyRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(colorPresets) { colorHex ->
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            com.sharkord.android.utils.ColorUtils.parseColorOrNull(colorHex) ?: Color.Transparent
                        )
                        .clickable { viewModel.bannerColor.value = colorHex }
                        .border(
                            width = if (bannerColor.equals(colorHex, ignoreCase = true)) 2.dp else 0.dp,
                            color = if (bannerColor.equals(colorHex, ignoreCase = true)) Color.White else Color.Transparent,
                            shape = CircleShape
                        )
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = bannerColor,
            onValueChange = { viewModel.bannerColor.value = it },
            label = { Text(stringResource(R.string.settings_bannerColorLabel) + " (Hex)", color = primaryText) },
            modifier = Modifier.fillMaxWidth(),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                focusedTextColor = foregroundText,
                unfocusedTextColor = primaryText,
                focusedIndicatorColor = accentColor
            )
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = { viewModel.saveProfile() },
            colors = ButtonDefaults.buttonColors(containerColor = accentColor),
            modifier = Modifier.align(Alignment.End),
            enabled = !uiState.isSavingProfile
        ) {
            if (uiState.isSavingProfile) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = SharkordTheme.colors.foregroundText)
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(stringResource(R.string.common_saveChanges))
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    var showDeleteDialog by remember { mutableStateOf(false) }
    var deleteConfirmed by remember { mutableStateOf(false) }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = cardColor,
            title = { Text(stringResource(R.string.settings_deleteAccount), color = foregroundText, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(stringResource(R.string.settings_deleteAccountConfirm), color = primaryText)
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = deleteConfirmed,
                            onCheckedChange = { deleteConfirmed = it },
                            colors = CheckboxDefaults.colors(checkedColor = Color(0xFFEF4444), uncheckedColor = primaryText)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(androidx.compose.ui.res.stringResource(com.sharkord.android.R.string.settings_irreversibleAction), color = foregroundText, fontSize = 14.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        viewModel.deleteAccount(onSuccess = onAccountDeleted)
                    },
                    enabled = deleteConfirmed,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444), disabledContainerColor = cardColor, disabledContentColor = primaryText.copy(alpha = 0.5f))
                ) {
                    Text(stringResource(R.string.common_delete), color = if(deleteConfirmed) SharkordTheme.colors.foregroundText else primaryText.copy(alpha=0.5f))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(stringResource(R.string.common_cancel), color = primaryText)
                }
            }
        )
    }

    SettingsSection(title = stringResource(com.sharkord.android.R.string.settings_dangerZoneGroup), cardColor = cardColor, foregroundText = foregroundText) {
        Text(stringResource(R.string.settings_deleteAccount), color = Color(0xFFEF4444), fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.settings_deleteAccountConfirm), color = primaryText, fontSize = 14.sp)
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = { showDeleteDialog = true },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
        ) {
            Text(stringResource(R.string.settings_deleteAccount), color = SharkordTheme.colors.foregroundText)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevicesTabContent(viewModel: UserSettingsViewModel, cardColor: Color, foregroundText: Color, primaryText: Color, accentColor: Color) {
    val defaultAudioRoute by viewModel.defaultAudioRoute.collectAsState()
    val echoCancellation by viewModel.echoCancellation.collectAsState()
    val noiseSuppression by viewModel.noiseSuppression.collectAsState()
    val autoGainControl by viewModel.autoGainControl.collectAsState()

    val defaultCamera by viewModel.defaultCamera.collectAsState()
    val frontVideoResolution by viewModel.frontVideoResolution.collectAsState()
    val frontVideoFps by viewModel.frontVideoFps.collectAsState()
    val backVideoResolution by viewModel.backVideoResolution.collectAsState()
    val backVideoFps by viewModel.backVideoFps.collectAsState()
    val mirrorFrontCamera by viewModel.mirrorFrontCamera.collectAsState()
    
    val videoCodec by viewModel.videoCodec.collectAsState()
    val availableVideoCodecs by viewModel.availableVideoCodecs.collectAsState()

    val screenShareResolution by viewModel.screenShareResolution.collectAsState()
    val screenShareFps by viewModel.screenShareFps.collectAsState()
    val screenDegradationPreference by viewModel.screenDegradationPreference.collectAsState()
    val stereoInput by viewModel.stereoInput.collectAsState()
    val microphoneBitrate by viewModel.microphoneBitrate.collectAsState()

    var expandedAudioRoute by remember { mutableStateOf(false) }
    var expandedMicBitrate by remember { mutableStateOf(false) }
    var expandedCamera by remember { mutableStateOf(false) }
    var expandedFrontVideoResolution by remember { mutableStateOf(false) }
    var expandedBackVideoResolution by remember { mutableStateOf(false) }
    var expandedScreenShareResolution by remember { mutableStateOf(false) }
    var expandedScreenShareFps by remember { mutableStateOf(false) }
    var expandedVideoCodec by remember { mutableStateOf(false) }
    var expandedScreenShareCodec by remember { mutableStateOf(false) }
    var expandedScreenDegradation by remember { mutableStateOf(false) }

    val context = LocalContext.current
    
    // screen share options derived from device capabilities
    val availableScreenShareResolutions = remember {
        try {
            val displayMetrics = context.resources.displayMetrics
            val w = displayMetrics.widthPixels
            val h = displayMetrics.heightPixels
            val nativeRes = "${maxOf(w, h)}x${minOf(w, h)}"
            val resList = mutableListOf(
                "${w}x${h} (Native)",
                "${w / 2}x${h / 2} (1/2 Native)",
                "${w / 3}x${h / 3} (1/3 Native)",
                "${w / 4}x${h / 4} (1/4 Native)"
            )
            // clean up duplicates if native matches one of the standards
            resList.distinctBy { it.split(" ")[0] }
        } catch (e: Exception) {
            listOf("1280x720 (Default)")
        }
    }
    
    val availableScreenShareFpsList = remember {
        try {
            val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager
            val maxRefreshRate = windowManager.defaultDisplay.refreshRate.toInt()
            val fpsList = mutableListOf(maxRefreshRate, 120, 60, 30, 15)
            fpsList.filter { it <= maxRefreshRate }.distinct().sortedDescending()
        } catch (e: Exception) {
            listOf(60, 30, 15)
        }
    }
    var availableFrontFormats by remember { mutableStateOf<List<String>>(emptyList()) }
    var availableBackFormats by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(Unit) {
        try {
            val enumerator: CameraEnumerator = if (Camera2Enumerator.isSupported(context)) {
                Camera2Enumerator(context)
            } else {
                Camera1Enumerator(true)
            }
            for (name in enumerator.deviceNames) {
                val formats = enumerator.getSupportedFormats(name)
                val formatsByFps = formats.groupBy { it.framerate.max / 1000 }
                val filteredFormats = mutableListOf<String>()
                
                for ((fps, fpsFormats) in formatsByFps) {
                    val sortedFormats = fpsFormats.sortedByDescending { it.width * it.height }
                    var lastArea = -1
                    for (format in sortedFormats) {
                        val area = format.width * format.height
                        if (lastArea == -1 || area <= lastArea * 0.85) {
                            filteredFormats.add("${format.width}x${format.height} @ ${fps}fps")
                            lastArea = area
                        }
                    }
                }
                
                val combinedList = filteredFormats
                    .sortedWith(compareByDescending<String> {
                        val parts = it.split(" @ ")
                        val res = parts[0].split("x")
                        res[0].toInt() * res[1].toInt()
                    }.thenByDescending {
                        val parts = it.split(" @ ")
                        parts[1].replace("fps", "").trim().toInt()
                    })
                    
                if (enumerator.isFrontFacing(name) && availableFrontFormats.isEmpty()) {
                    availableFrontFormats = combinedList
                } else if (!enumerator.isFrontFacing(name) && availableBackFormats.isEmpty()) {
                    availableBackFormats = combinedList
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        
        if (availableFrontFormats.isEmpty()) {
            availableFrontFormats = listOf("1280x720 @ 30fps")
        }
        if (availableBackFormats.isEmpty()) {
            availableBackFormats = listOf("1280x720 @ 30fps")
        }
    }

    SettingsSection(title = stringResource(com.sharkord.android.R.string.settings_audioSettingsGroup), cardColor = cardColor, foregroundText = foregroundText) {
        ExposedDropdownMenuBox(
            expanded = expandedAudioRoute,
            onExpandedChange = { expandedAudioRoute = !expandedAudioRoute },
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = defaultAudioRoute,
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(R.string.settings_defaultAudioRoute)) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedAudioRoute) },
                modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedTextColor = foregroundText, unfocusedTextColor = primaryText
                )
            )
            ExposedDropdownMenu(expanded = expandedAudioRoute, onDismissRequest = { expandedAudioRoute = false }) {
                listOf("None", "Speaker", "Earpiece", "Bluetooth").forEach { route ->
                    DropdownMenuItem(text = { Text(route) }, onClick = { viewModel.saveDefaultAudioRoute(route); expandedAudioRoute = false })
                }
            }
        }
        
        Spacer(modifier = Modifier.height(16.dp))
        
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_echoCancellationLabel), color = foregroundText, modifier = Modifier.weight(1f))
            Switch(checked = echoCancellation, onCheckedChange = { viewModel.saveEchoCancellation(it) }, colors = SwitchDefaults.colors(checkedThumbColor = accentColor, checkedTrackColor = accentColor.copy(alpha = 0.5f)))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_noiseSuppressionLabel), color = foregroundText, modifier = Modifier.weight(1f))
            Switch(checked = noiseSuppression, onCheckedChange = { viewModel.saveNoiseSuppression(it) }, colors = SwitchDefaults.colors(checkedThumbColor = accentColor, checkedTrackColor = accentColor.copy(alpha = 0.5f)))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_autoGainControlLabel), color = foregroundText, modifier = Modifier.weight(1f))
            Switch(checked = autoGainControl, onCheckedChange = { viewModel.saveAutoGainControl(it) }, colors = SwitchDefaults.colors(checkedThumbColor = accentColor, checkedTrackColor = accentColor.copy(alpha = 0.5f)))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_stereoInputLabel), color = foregroundText, modifier = Modifier.weight(1f))
            Switch(checked = stereoInput, onCheckedChange = { viewModel.saveStereoInput(it) }, colors = SwitchDefaults.colors(checkedThumbColor = accentColor, checkedTrackColor = accentColor.copy(alpha = 0.5f)))
        }
        Spacer(modifier = Modifier.height(12.dp))
        ExposedDropdownMenuBox(
            expanded = expandedMicBitrate,
            onExpandedChange = { expandedMicBitrate = !expandedMicBitrate },
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = "$microphoneBitrate kbps",
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(R.string.settings_microphoneBitrateLabel)) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedMicBitrate) },
                modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedTextColor = foregroundText, unfocusedTextColor = primaryText
                )
            )
            ExposedDropdownMenu(expanded = expandedMicBitrate, onDismissRequest = { expandedMicBitrate = false }) {
                listOf(32, 64, 96, 128, 192, 256, 320).forEach { bitrate ->
                    DropdownMenuItem(text = { Text("$bitrate kbps") }, onClick = { viewModel.saveMicrophoneBitrate(bitrate); expandedMicBitrate = false })
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    SettingsSection(title = stringResource(com.sharkord.android.R.string.settings_videoSettingsGroup), cardColor = cardColor, foregroundText = foregroundText) {
        ExposedDropdownMenuBox(
            expanded = expandedCamera,
            onExpandedChange = { expandedCamera = !expandedCamera },
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = defaultCamera,
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(R.string.settings_defaultCamera)) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedCamera) },
                modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedTextColor = foregroundText, unfocusedTextColor = primaryText
                )
            )
            ExposedDropdownMenu(expanded = expandedCamera, onDismissRequest = { expandedCamera = false }) {
                listOf("Front", "Back").forEach { cam ->
                    DropdownMenuItem(text = { Text(cam) }, onClick = { viewModel.saveDefaultCamera(cam); expandedCamera = false })
                }
            }
        }
        
        Spacer(modifier = Modifier.height(16.dp))
        Text(stringResource(R.string.settings_frontCameraSettings), color = accentColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(8.dp))
        
        ExposedDropdownMenuBox(
            expanded = expandedFrontVideoResolution,
            onExpandedChange = { expandedFrontVideoResolution = !expandedFrontVideoResolution },
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = "$frontVideoResolution @ ${frontVideoFps}fps",
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(R.string.settings_cameraFormatLabel)) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedFrontVideoResolution) },
                modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedTextColor = foregroundText, unfocusedTextColor = primaryText
                )
            )
            ExposedDropdownMenu(expanded = expandedFrontVideoResolution, onDismissRequest = { expandedFrontVideoResolution = false }) {
                availableFrontFormats.forEach { formatStr ->
                    DropdownMenuItem(text = { Text(formatStr) }, onClick = { 
                        val parts = formatStr.split(" @ ")
                        viewModel.saveFrontVideoResolution(parts[0])
                        viewModel.saveFrontVideoFps(parts[1].replace("fps", "").trim().toInt())
                        expandedFrontVideoResolution = false 
                    })
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Text(stringResource(R.string.settings_backCameraSettings), color = accentColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(8.dp))
        
        ExposedDropdownMenuBox(
            expanded = expandedBackVideoResolution,
            onExpandedChange = { expandedBackVideoResolution = !expandedBackVideoResolution },
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = "$backVideoResolution @ ${backVideoFps}fps",
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(R.string.settings_cameraFormatLabel)) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedBackVideoResolution) },
                modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedTextColor = foregroundText, unfocusedTextColor = primaryText
                )
            )
            ExposedDropdownMenu(expanded = expandedBackVideoResolution, onDismissRequest = { expandedBackVideoResolution = false }) {
                availableBackFormats.forEach { formatStr ->
                    DropdownMenuItem(text = { Text(formatStr) }, onClick = { 
                        val parts = formatStr.split(" @ ")
                        viewModel.saveBackVideoResolution(parts[0])
                        viewModel.saveBackVideoFps(parts[1].replace("fps", "").trim().toInt())
                        expandedBackVideoResolution = false 
                    })
                }
            }
        }
        
        Spacer(modifier = Modifier.height(12.dp))
        
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_mirrorOwnVideoLabel), color = foregroundText, modifier = Modifier.weight(1f))
            Switch(checked = mirrorFrontCamera, onCheckedChange = { viewModel.saveMirrorFrontCamera(it) }, colors = SwitchDefaults.colors(checkedThumbColor = accentColor, checkedTrackColor = accentColor.copy(alpha = 0.5f)))
        }
        
        Spacer(modifier = Modifier.height(16.dp))

        ExposedDropdownMenuBox(
            expanded = expandedVideoCodec,
            onExpandedChange = { expandedVideoCodec = !expandedVideoCodec },
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = videoCodec,
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(R.string.settings_videoCodecLabel)) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedVideoCodec) },
                modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedTextColor = foregroundText, unfocusedTextColor = primaryText
                )
            )
            ExposedDropdownMenu(expanded = expandedVideoCodec, onDismissRequest = { expandedVideoCodec = false }) {
                availableVideoCodecs.forEach { codec ->
                    DropdownMenuItem(text = { Text(codec) }, onClick = { viewModel.saveVideoCodec(codec); expandedVideoCodec = false })
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    SettingsSection(title = stringResource(com.sharkord.android.R.string.settings_screenShareSettingsGroup), cardColor = cardColor, foregroundText = foregroundText) {
        ExposedDropdownMenuBox(
            expanded = expandedScreenShareResolution,
            onExpandedChange = { expandedScreenShareResolution = !expandedScreenShareResolution },
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = screenShareResolution,
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(R.string.settings_videoResolutionLabel)) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedScreenShareResolution) },
                modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedTextColor = foregroundText, unfocusedTextColor = primaryText
                )
            )
            ExposedDropdownMenu(expanded = expandedScreenShareResolution, onDismissRequest = { expandedScreenShareResolution = false }) {
                availableScreenShareResolutions.forEach { resOption ->
                    val actualValue = resOption.split(" ")[0]
                    DropdownMenuItem(text = { Text(resOption) }, onClick = { viewModel.saveScreenShareResolution(actualValue); expandedScreenShareResolution = false })
                }
            }
        }
        
        Spacer(modifier = Modifier.height(12.dp))

        ExposedDropdownMenuBox(
            expanded = expandedScreenShareFps,
            onExpandedChange = { expandedScreenShareFps = !expandedScreenShareFps },
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = "$screenShareFps fps",
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(R.string.settings_videoFramerateLabel)) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedScreenShareFps) },
                modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedTextColor = foregroundText, unfocusedTextColor = primaryText
                )
            )
            ExposedDropdownMenu(expanded = expandedScreenShareFps, onDismissRequest = { expandedScreenShareFps = false }) {
                availableScreenShareFpsList.forEach { fps ->
                    DropdownMenuItem(text = { Text("$fps fps") }, onClick = { viewModel.saveScreenShareFps(fps); expandedScreenShareFps = false })
                }
            }
        }
        
        Spacer(modifier = Modifier.height(12.dp))

        ExposedDropdownMenuBox(
            expanded = expandedScreenShareCodec,
            onExpandedChange = { expandedScreenShareCodec = !expandedScreenShareCodec },
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = videoCodec,
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(R.string.settings_screenShareCodecLabel)) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedScreenShareCodec) },
                modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedTextColor = foregroundText, unfocusedTextColor = primaryText
                )
            )
            ExposedDropdownMenu(expanded = expandedScreenShareCodec, onDismissRequest = { expandedScreenShareCodec = false }) {
                availableVideoCodecs.forEach { codec ->
                    DropdownMenuItem(text = { Text(codec) }, onClick = { viewModel.saveVideoCodec(codec); expandedScreenShareCodec = false })
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        val degradationOptions = listOf(
            "auto" to stringResource(R.string.settings_screenDegradationAuto),
            "balanced" to stringResource(R.string.settings_screenDegradationBalanced),
            "maintain-framerate" to stringResource(R.string.settings_screenDegradationFramerate),
            "maintain-resolution" to stringResource(R.string.settings_screenDegradationResolution)
        )
        val currentDegradationLabel = degradationOptions.firstOrNull { it.first == screenDegradationPreference }?.second ?: degradationOptions.first().second
        ExposedDropdownMenuBox(
            expanded = expandedScreenDegradation,
            onExpandedChange = { expandedScreenDegradation = !expandedScreenDegradation },
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = currentDegradationLabel,
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(R.string.settings_screenDegradationPreferenceLabel)) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedScreenDegradation) },
                modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedTextColor = foregroundText, unfocusedTextColor = primaryText
                )
            )
            ExposedDropdownMenu(expanded = expandedScreenDegradation, onDismissRequest = { expandedScreenDegradation = false }) {
                degradationOptions.forEach { (value, label) ->
                    DropdownMenuItem(text = { Text(label) }, onClick = { viewModel.saveScreenDegradationPreference(value); expandedScreenDegradation = false })
                }
            }
        }
    }
}

@Composable
fun PasswordTabContent(viewModel: UserSettingsViewModel, cardColor: Color, foregroundText: Color, primaryText: Color, accentColor: Color) {
    val current by viewModel.currentPassword.collectAsState()
    val new by viewModel.newPassword.collectAsState()
    val confirm by viewModel.confirmNewPassword.collectAsState()
    val recoveryPassword by viewModel.recoveryCodePassword.collectAsState()
    val generatedRecoveryCode by viewModel.generatedRecoveryCode.collectAsState()
    val isGeneratingRecoveryCode by viewModel.isGeneratingRecoveryCode.collectAsState()
    val uiState by viewModel.uiState.collectAsState()
    val clipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current
    val context = LocalContext.current
    
    SettingsSection(title = stringResource(com.sharkord.android.R.string.settings_passwordTitle), cardColor = cardColor, foregroundText = foregroundText) {
        OutlinedTextField(
            value = current,
            onValueChange = { viewModel.currentPassword.value = it },
            label = { Text(stringResource(R.string.settings_currentPasswordLabel), color = primaryText) },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                focusedTextColor = foregroundText, unfocusedTextColor = primaryText, focusedIndicatorColor = accentColor
            )
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = new,
            onValueChange = { viewModel.newPassword.value = it },
            label = { Text(stringResource(R.string.settings_newPasswordLabel), color = primaryText) },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                focusedTextColor = foregroundText, unfocusedTextColor = primaryText, focusedIndicatorColor = accentColor
            )
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = confirm,
            onValueChange = { viewModel.confirmNewPassword.value = it },
            label = { Text(stringResource(R.string.settings_confirmNewPasswordLabel), color = primaryText) },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                focusedTextColor = foregroundText, unfocusedTextColor = primaryText, focusedIndicatorColor = accentColor
            )
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = { viewModel.updatePassword() },
            colors = ButtonDefaults.buttonColors(containerColor = accentColor),
            modifier = Modifier.align(Alignment.End),
            enabled = !uiState.isSavingPassword && current.isNotEmpty() && new.isNotEmpty() && confirm.isNotEmpty()
        ) {
            if (uiState.isSavingPassword) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = SharkordTheme.colors.foregroundText)
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(stringResource(R.string.settings_updatePasswordBtn))
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    SettingsSection(title = stringResource(R.string.settings_recoveryCodeTitle), cardColor = cardColor, foregroundText = foregroundText) {
        Text(
            text = stringResource(R.string.settings_recoveryCodeDesc),
            color = primaryText,
            fontSize = 12.sp
        )
        Spacer(modifier = Modifier.height(12.dp))

        if (!generatedRecoveryCode.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(SharkordTheme.colors.bgColor)
                    .padding(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = generatedRecoveryCode!!,
                        color = foregroundText,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    OutlinedButton(
                        onClick = {
                            clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(generatedRecoveryCode!!))
                            android.widget.Toast.makeText(context, context.getString(R.string.common_copied), android.widget.Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.common_copy), color = accentColor)
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        OutlinedTextField(
            value = recoveryPassword,
            onValueChange = { viewModel.recoveryCodePassword.value = it },
            label = { Text(stringResource(R.string.settings_currentPasswordLabel), color = primaryText) },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                focusedTextColor = foregroundText, unfocusedTextColor = primaryText, focusedIndicatorColor = accentColor
            )
        )
        Spacer(modifier = Modifier.height(12.dp))
        Button(
            onClick = { viewModel.generateRecoveryCode() },
            colors = ButtonDefaults.buttonColors(containerColor = accentColor),
            modifier = Modifier.align(Alignment.End),
            enabled = !isGeneratingRecoveryCode && recoveryPassword.isNotEmpty()
        ) {
            if (isGeneratingRecoveryCode) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = SharkordTheme.colors.foregroundText)
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(stringResource(R.string.settings_generateRecoveryCodeBtn))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsTabContent(cardColor: Color, foregroundText: Color, primaryText: Color, accentColor: Color) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("SharkordSettings", android.content.Context.MODE_PRIVATE) }
    
    var allMessages by remember { mutableStateOf(prefs.getBoolean("notif_all_messages", false)) }
    var mentionsOnly by remember { mutableStateOf(prefs.getBoolean("notif_mentions_only", false)) }
    var dmNotifications by remember { mutableStateOf(prefs.getBoolean("notif_dms", false)) }
    var repliesNotifications by remember { mutableStateOf(prefs.getBoolean("notif_replies", false)) }
    var syncFreq by remember { mutableStateOf(prefs.getString("notif_sync_freq", "Off") ?: "Off") }
    var expandedFreq by remember { mutableStateOf(false) }

    var isBatteryOptimized by remember { mutableStateOf(true) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                val powerManager = context.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager
                isBatteryOptimized = !powerManager.isIgnoringBatteryOptimizations(context.packageName)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val notificationPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) {}

    fun checkAndRequestPermission() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // helper to schedule work
    val updateWorkManager = { freq: String ->
        if (freq != "Off") checkAndRequestPermission()
        val workManager = androidx.work.WorkManager.getInstance(context)
        when (freq) {
            "15 minutes" -> {
                val req = androidx.work.PeriodicWorkRequestBuilder<com.sharkord.android.data.network.MessageSyncWorker>(15, java.util.concurrent.TimeUnit.MINUTES)
                    .setConstraints(androidx.work.Constraints.Builder().setRequiredNetworkType(androidx.work.NetworkType.CONNECTED).build())
                    .build()
                workManager.enqueueUniquePeriodicWork("MessageSync", androidx.work.ExistingPeriodicWorkPolicy.UPDATE, req)
            }
            "30 minutes" -> {
                val req = androidx.work.PeriodicWorkRequestBuilder<com.sharkord.android.data.network.MessageSyncWorker>(30, java.util.concurrent.TimeUnit.MINUTES)
                    .setConstraints(androidx.work.Constraints.Builder().setRequiredNetworkType(androidx.work.NetworkType.CONNECTED).build())
                    .build()
                workManager.enqueueUniquePeriodicWork("MessageSync", androidx.work.ExistingPeriodicWorkPolicy.UPDATE, req)
            }
            "1 Hour" -> {
                val req = androidx.work.PeriodicWorkRequestBuilder<com.sharkord.android.data.network.MessageSyncWorker>(1, java.util.concurrent.TimeUnit.HOURS)
                    .setConstraints(androidx.work.Constraints.Builder().setRequiredNetworkType(androidx.work.NetworkType.CONNECTED).build())
                    .build()
                workManager.enqueueUniquePeriodicWork("MessageSync", androidx.work.ExistingPeriodicWorkPolicy.UPDATE, req)
            }
            else -> {
                workManager.cancelUniqueWork("MessageSync")
            }
        }
    }

    SettingsSection(title = stringResource(com.sharkord.android.R.string.settings_notificationsTitle), cardColor = cardColor, foregroundText = foregroundText) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_allMessagesLabel), color = foregroundText)
                Text(stringResource(R.string.settings_allMessagesDesc), color = primaryText, fontSize = 12.sp)
            }
            Switch(
                checked = allMessages, 
                onCheckedChange = { 
                    allMessages = it
                    prefs.edit().putBoolean("notif_all_messages", it).apply()
                    if (it) checkAndRequestPermission()
                }, 
                colors = SwitchDefaults.colors(checkedThumbColor = accentColor, checkedTrackColor = accentColor.copy(alpha = 0.5f))
            )
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = SharkordTheme.colors.foregroundText.copy(alpha = 0.1f))
        
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_mentionsOnlyLabel), color = foregroundText)
                Text(stringResource(R.string.settings_mentionsOnlyDesc), color = primaryText, fontSize = 12.sp)
            }
            Switch(
                checked = mentionsOnly, 
                onCheckedChange = { 
                    mentionsOnly = it
                    prefs.edit().putBoolean("notif_mentions_only", it).apply()
                    if (it) checkAndRequestPermission()
                }, 
                colors = SwitchDefaults.colors(checkedThumbColor = accentColor, checkedTrackColor = accentColor.copy(alpha = 0.5f))
            )
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = SharkordTheme.colors.foregroundText.copy(alpha = 0.1f))
        
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_dmNotificationsLabel), color = foregroundText)
                Text(stringResource(R.string.settings_dmNotificationsDesc), color = primaryText, fontSize = 12.sp)
            }
            Switch(
                checked = dmNotifications, 
                onCheckedChange = { 
                    dmNotifications = it
                    prefs.edit().putBoolean("notif_dms", it).apply()
                    if (it) checkAndRequestPermission()
                }, 
                colors = SwitchDefaults.colors(checkedThumbColor = accentColor, checkedTrackColor = accentColor.copy(alpha = 0.5f))
            )
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = SharkordTheme.colors.foregroundText.copy(alpha = 0.1f))
        
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_repliesNotificationsLabel), color = foregroundText)
                Text(stringResource(R.string.settings_repliesNotificationsDesc), color = primaryText, fontSize = 12.sp)
            }
            Switch(
                checked = repliesNotifications, 
                onCheckedChange = { 
                    repliesNotifications = it
                    prefs.edit().putBoolean("notif_replies", it).apply()
                    if (it) checkAndRequestPermission()
                }, 
                colors = SwitchDefaults.colors(checkedThumbColor = accentColor, checkedTrackColor = accentColor.copy(alpha = 0.5f))
            )
        }
        
        HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp), color = SharkordTheme.colors.foregroundText.copy(alpha = 0.1f))
        
        Text(androidx.compose.ui.res.stringResource(com.sharkord.android.R.string.settings_backgroundSyncPull), color = foregroundText, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            "Because there is no Push Notification payload waking up the app, the background worker has to temporarily connect to the server to check for unread messages. This will use a small amount of background data.",
            color = primaryText, fontSize = 12.sp
        )
        Spacer(modifier = Modifier.height(12.dp))
        ExposedDropdownMenuBox(
            expanded = expandedFreq,
            onExpandedChange = { expandedFreq = !expandedFreq }
        ) {
            OutlinedTextField(
                value = syncFreq,
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(com.sharkord.android.R.string.settings_pullFrequency)) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedFreq) },
                modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedTextColor = foregroundText, unfocusedTextColor = primaryText
                )
            )
            ExposedDropdownMenu(expanded = expandedFreq, onDismissRequest = { expandedFreq = false }) {
                listOf("Off", "15 minutes", "30 minutes", "1 Hour").forEach { freq ->
                    DropdownMenuItem(text = { Text(freq) }, onClick = { 
                        syncFreq = freq
                        expandedFreq = false
                        prefs.edit().putString("notif_sync_freq", freq).apply()
                        updateWorkManager(freq)
                    })
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // battery optimization warning
        if (syncFreq != "Off" && isBatteryOptimized) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(cardColor, RoundedCornerShape(8.dp))
                    .padding(12.dp)
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Warning, contentDescription = "Warning", tint = accentColor, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(androidx.compose.ui.res.stringResource(com.sharkord.android.R.string.settings_batteryOptimization), color = foregroundText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "Android may restrict background syncing if this app is battery optimized. For strictly reliable notifications, please disable battery optimization for Sharkord.",
                        color = primaryText, fontSize = 12.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = {
                            val intent = android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                            context.startActivity(intent)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = accentColor)
                    ) {
                        Text(androidx.compose.ui.res.stringResource(com.sharkord.android.R.string.settings_openSettings), color = SharkordTheme.colors.onAccentColor)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSettingsTabContent(viewModel: UserSettingsViewModel, cardColor: Color, foregroundText: Color, primaryText: Color, accentColor: Color) {
    val maxDiskCacheMb by viewModel.maxDiskCacheMb.collectAsState()
    val autoLogin by viewModel.autoLogin.collectAsState()
    val alwaysRequireBiometrics by viewModel.alwaysRequireBiometrics.collectAsState()
    val hasBiometrics by viewModel.hasBiometrics.collectAsState()
    val enableFloatingPip by viewModel.enableFloatingPip.collectAsState()

    val displaySize = if (maxDiskCacheMb >= 1024) {
        String.format(java.util.Locale.US, "%.1f GB", maxDiskCacheMb / 1024f)
    } else {
        "${maxDiskCacheMb} MB"
    }

    val context = LocalContext.current
    val currentThemeColor by AppThemeManager.themeColor.collectAsState()
    var themeColorInput by remember { mutableStateOf(currentThemeColor) }
    var themeColorError by remember { mutableStateOf(false) }
    LaunchedEffect(currentThemeColor) {
        themeColorInput = currentThemeColor
        themeColorError = false
    }
    val applyThemeColor: (String, Boolean) -> Unit = { color, showToast ->
        val applied = AppThemeManager.setThemeColor(color)
        if (applied != null) {
            themeColorInput = applied
            themeColorError = false
            if (showToast) {
                android.widget.Toast.makeText(
                    context,
                    context.getString(R.string.settings_appThemeSaved),
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        } else {
            themeColorError = true
        }
    }
    val themeColorPresets = listOf(
        DEFAULT_THEME_COLOR_HEX, "#F44336", "#E91E63", "#9C27B0", "#673AB7", "#3F51B5",
        "#2196F3", "#03A9F4", "#00BCD4", "#009688", "#4CAF50", "#8BC34A",
        "#FFEB3B", "#FFC107", "#FF9800", "#FF5722", "#795548", "#9E9E9E", "#607D8B"
    )

    SettingsSection(title = stringResource(R.string.settings_appearanceGroup), cardColor = cardColor, foregroundText = foregroundText) {
        Text(stringResource(R.string.settings_appThemeColorLabel), color = foregroundText, fontWeight = FontWeight.SemiBold)
        Spacer(modifier = Modifier.height(4.dp))
        Text(stringResource(R.string.settings_appThemeColorDesc), color = primaryText, fontSize = 12.sp)
        Spacer(modifier = Modifier.height(12.dp))
        LazyRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(themeColorPresets) { preset ->
                val isSelected = normalizeThemeColorHex(themeColorInput)?.equals(preset, ignoreCase = true) == true
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(com.sharkord.android.utils.ColorUtils.parseColorOrNull(preset) ?: Color.Transparent)
                        .clickable {
                            themeColorInput = preset
                            themeColorError = false
                            applyThemeColor(preset, false)
                        }
                        .border(
                            width = if (isSelected) 3.dp else 0.dp,
                            color = if (isSelected) foregroundText else Color.Transparent,
                            shape = CircleShape
                        )
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = themeColorInput,
            onValueChange = {
                themeColorInput = it
                themeColorError = false
            },
            label = { Text(stringResource(R.string.settings_appThemeColorLabel) + " (Hex)", color = primaryText) },
            isError = themeColorError,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                focusedTextColor = foregroundText,
                unfocusedTextColor = primaryText,
                focusedIndicatorColor = if (themeColorError) Color(0xFFEF4444) else accentColor,
                cursorColor = accentColor
            )
        )
        if (themeColorError) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(stringResource(R.string.settings_appThemeColorInvalid), color = Color(0xFFEF4444), fontSize = 12.sp)
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = { applyThemeColor(themeColorInput, true) },
                colors = ButtonDefaults.buttonColors(containerColor = accentColor)
            ) {
                Text(stringResource(R.string.common_save))
            }
            OutlinedButton(
                onClick = {
                    themeColorInput = DEFAULT_THEME_COLOR_HEX
                    applyThemeColor(DEFAULT_THEME_COLOR_HEX, true)
                },
                border = androidx.compose.foundation.BorderStroke(1.dp, primaryText.copy(alpha = 0.4f))
            ) {
                Text(stringResource(R.string.settings_appThemeReset), color = foregroundText)
            }
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    SettingsSection(title = stringResource(com.sharkord.android.R.string.settings_securityAccessGroup), cardColor = cardColor, foregroundText = foregroundText) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.connect_autoLoginLabel), color = foregroundText)
                Text(androidx.compose.ui.res.stringResource(com.sharkord.android.R.string.settings_rememberCredentials), color = primaryText, fontSize = 12.sp)
            }
            Switch(checked = autoLogin, onCheckedChange = { viewModel.saveAutoLogin(it) }, colors = SwitchDefaults.colors(checkedThumbColor = accentColor, checkedTrackColor = accentColor.copy(alpha = 0.5f)))
        }
        
        Spacer(modifier = Modifier.height(16.dp))
        
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_requireBiometrics), color = foregroundText)
                Text(stringResource(R.string.settings_requireBiometricsDesc), color = primaryText, fontSize = 12.sp)
            }
            Switch(checked = alwaysRequireBiometrics, onCheckedChange = { viewModel.saveAlwaysRequireBiometrics(it) }, enabled = hasBiometrics, colors = SwitchDefaults.colors(checkedThumbColor = accentColor, checkedTrackColor = accentColor.copy(alpha = 0.5f)))
        }
        
        if (hasBiometrics) {
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = { viewModel.removeBiometrics() },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.settings_removeBiometrics), color = SharkordTheme.colors.foregroundText)
            }
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    val updatePrefs = remember { context.getSharedPreferences("SharkordSettings", android.content.Context.MODE_PRIVATE) }
    var checkUpdatesOnStartup by remember { mutableStateOf(!updatePrefs.getBoolean("never_remind_updates", false)) }
    val alwaysShowAllEmbeds by viewModel.alwaysShowAllEmbeds.collectAsState()
    val disableEmbeds by viewModel.disableEmbeds.collectAsState()
    val overlayPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val granted = android.provider.Settings.canDrawOverlays(context)
        viewModel.saveEnableFloatingPip(granted)
    }

    SettingsSection(title = stringResource(R.string.settings_appFeaturesGroup), cardColor = cardColor, foregroundText = foregroundText) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(androidx.compose.ui.res.stringResource(com.sharkord.android.R.string.settings_pipWindow), color = foregroundText)
                Text(androidx.compose.ui.res.stringResource(com.sharkord.android.R.string.settings_pipWindowDesc), color = primaryText, fontSize = 12.sp)
            }
            Switch(
                checked = enableFloatingPip && android.provider.Settings.canDrawOverlays(context),
                onCheckedChange = { checked ->
                    if (checked) {
                        if (!android.provider.Settings.canDrawOverlays(context)) {
                            val intent = Intent(
                                android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${context.packageName}")
                            )
                            overlayPermissionLauncher.launch(intent)
                        } else {
                            viewModel.saveEnableFloatingPip(true)
                        }
                    } else {
                        viewModel.saveEnableFloatingPip(false)
                    }
                },
                colors = SwitchDefaults.colors(checkedThumbColor = accentColor, checkedTrackColor = accentColor.copy(alpha = 0.5f))
            )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = SharkordTheme.colors.foregroundText.copy(alpha = 0.1f))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_checkUpdatesOnStartupLabel), color = foregroundText)
                Text(stringResource(R.string.settings_checkUpdatesOnStartupDesc), color = primaryText, fontSize = 12.sp)
            }
            Switch(
                checked = checkUpdatesOnStartup,
                onCheckedChange = { enabled ->
                    checkUpdatesOnStartup = enabled
                    updatePrefs.edit().putBoolean("never_remind_updates", !enabled).apply()
                },
                colors = SwitchDefaults.colors(checkedThumbColor = accentColor, checkedTrackColor = accentColor.copy(alpha = 0.5f))
            )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = SharkordTheme.colors.foregroundText.copy(alpha = 0.1f))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.settings_alwaysShowAllEmbedsLabel),
                    color = if (disableEmbeds) foregroundText.copy(alpha = 0.4f) else foregroundText
                )
                Text(
                    stringResource(R.string.settings_alwaysShowAllEmbedsDesc),
                    color = if (disableEmbeds) primaryText.copy(alpha = 0.4f) else primaryText,
                    fontSize = 12.sp
                )
            }
            Switch(
                checked = alwaysShowAllEmbeds && !disableEmbeds,
                enabled = !disableEmbeds,
                onCheckedChange = { viewModel.saveAlwaysShowAllEmbeds(it) },
                colors = SwitchDefaults.colors(checkedThumbColor = accentColor, checkedTrackColor = accentColor.copy(alpha = 0.5f))
            )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = SharkordTheme.colors.foregroundText.copy(alpha = 0.1f))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_disableEmbedsLabel), color = foregroundText)
                Text(stringResource(R.string.settings_disableEmbedsDesc), color = primaryText, fontSize = 12.sp)
            }
            Switch(
                checked = disableEmbeds,
                onCheckedChange = { viewModel.saveDisableEmbeds(it) },
                colors = SwitchDefaults.colors(checkedThumbColor = accentColor, checkedTrackColor = accentColor.copy(alpha = 0.5f))
            )
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    SettingsSection(title = stringResource(com.sharkord.android.R.string.settings_storagePreferencesGroup), cardColor = cardColor, foregroundText = foregroundText) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_maxDiskCacheSize), color = foregroundText)
                Text(stringResource(R.string.settings_maxDiskCacheSizeDesc), color = primaryText, fontSize = 12.sp)
            }
            Text(displaySize, color = accentColor, fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.height(8.dp))
        Slider(
            value = maxDiskCacheMb.toFloat(),
            onValueChange = { viewModel.saveMaxDiskCacheMb(it.toInt()) },
            valueRange = 50f..10000f,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = accentColor.copy(alpha = 0.2f)
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }

    Spacer(modifier = Modifier.height(16.dp))

    val compressMedia by viewModel.compressMedia.collectAsState()
    val mediaCodec by viewModel.mediaCodec.collectAsState()
    val mediaQuality by viewModel.mediaQuality.collectAsState()
    var expandedMediaCodec by remember { mutableStateOf(false) }
    var expandedMediaQuality by remember { mutableStateOf(false) }

    SettingsSection(title = stringResource(com.sharkord.android.R.string.settings_mediaCompressionGroup), cardColor = cardColor, foregroundText = foregroundText) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_compressMediaLabel), color = foregroundText)
                Text(stringResource(R.string.settings_compressMediaDesc), color = primaryText, fontSize = 12.sp)
            }
            Switch(checked = compressMedia, onCheckedChange = { viewModel.saveCompressMedia(it) }, colors = SwitchDefaults.colors(checkedThumbColor = accentColor, checkedTrackColor = accentColor.copy(alpha = 0.5f)))
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = compressMedia,
            enter = androidx.compose.animation.expandVertically() + androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.shrinkVertically() + androidx.compose.animation.fadeOut()
        ) {
            Column {
            Spacer(modifier = Modifier.height(16.dp))
            
            // codec dropdown
            ExposedDropdownMenuBox(
                expanded = expandedMediaCodec,
                onExpandedChange = { expandedMediaCodec = !expandedMediaCodec }
            ) {
                OutlinedTextField(
                    value = mediaCodec,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(stringResource(R.string.settings_mediaCodecLabel)) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedMediaCodec) },
                    modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        focusedTextColor = foregroundText, unfocusedTextColor = primaryText
                    )
                )
                ExposedDropdownMenu(expanded = expandedMediaCodec, onDismissRequest = { expandedMediaCodec = false }) {
                    val supportedCodecs = remember { com.sharkord.android.utils.VideoCodecUtils.getSupportedHardwareEncoders() }
                    supportedCodecs.forEach { codec ->
                        DropdownMenuItem(text = { Text(codec) }, onClick = { viewModel.saveMediaCodec(codec); expandedMediaCodec = false })
                    }
                }
            }
            
            Spacer(modifier = Modifier.height(12.dp))
            
            // quality dropdown
            ExposedDropdownMenuBox(
                expanded = expandedMediaQuality,
                onExpandedChange = { expandedMediaQuality = !expandedMediaQuality }
            ) {
                OutlinedTextField(
                    value = mediaQuality,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(stringResource(R.string.settings_mediaQualityLabel)) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedMediaQuality) },
                    modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        focusedTextColor = foregroundText, unfocusedTextColor = primaryText
                    )
                )
                ExposedDropdownMenu(expanded = expandedMediaQuality, onDismissRequest = { expandedMediaQuality = false }) {
                    listOf("High", "Medium", "Low").forEach { quality ->
                        DropdownMenuItem(text = { Text(quality) }, onClick = { viewModel.saveMediaQuality(quality); expandedMediaQuality = false })
                    }
                }
            }
            }
        }
    }
}

@Composable
fun InfoTabContent(cardColor: Color, foregroundText: Color, primaryText: Color, accentColor: Color) {
    val context = LocalContext.current
    val packageInfo = remember { context.packageManager.getPackageInfo(context.packageName, 0) }
    val versionName = packageInfo.versionName ?: "Unknown"

    val coroutineScope = rememberCoroutineScope()
    var isChecking by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var updateInfo by remember { mutableStateOf<com.sharkord.android.utils.UpdateInfo?>(null) }
    var currentToast by remember { mutableStateOf<android.widget.Toast?>(null) }
    val upToDateMsg = stringResource(R.string.settings_upToDateTitle)

    SettingsSection(title = stringResource(R.string.settings_versionInfoGroup), cardColor = cardColor, foregroundText = foregroundText) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = !isChecking) {
                    isChecking = true
                    coroutineScope.launch {
                        val info = com.sharkord.android.utils.UpdateManager.checkForUpdates(context)
                        isChecking = false
                        if (info != null && info.hasUpdate) {
                            updateInfo = info
                            showUpdateDialog = true
                        } else {
                            currentToast?.cancel()
                            val toast = android.widget.Toast.makeText(context, upToDateMsg, android.widget.Toast.LENGTH_SHORT)
                            currentToast = toast
                            toast.show()
                        }
                    }
                }
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_infoTabAppVersion), color = foregroundText)
                Text(stringResource(R.string.settings_infoTabAppVersionDesc), color = primaryText, fontSize = 12.sp)
            }
            Text(versionName, color = accentColor, fontWeight = FontWeight.Bold)
        }
        
        Spacer(modifier = Modifier.height(16.dp))
        
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Vigno04/sharkord-android"))
                    context.startActivity(intent)
                }
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_infoTabGithub), color = foregroundText)
                Text(stringResource(R.string.settings_infoTabGithubDesc), color = primaryText, fontSize = 12.sp)
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Vigno04/sharkord-android/issues/new"))
                    context.startActivity(intent)
                }
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_infoTabReportBug), color = foregroundText)
                Text(stringResource(R.string.settings_infoTabReportBugDesc), color = primaryText, fontSize = 12.sp)
            }
        }
    }

    val crashesDir = java.io.File(context.filesDir, "crashes")
    val crashFiles = remember {
        crashesDir.listFiles()?.filter { it.name.startsWith("crash_") && it.name.endsWith(".txt") }?.sortedByDescending { it.lastModified() } ?: emptyList()
    }

    if (crashFiles.isNotEmpty()) {
        Spacer(modifier = Modifier.height(16.dp))
        SettingsSection(title = stringResource(R.string.settings_infoTabCrashLogs), cardColor = cardColor, foregroundText = foregroundText) {
            crashFiles.forEach { file ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(intent, context.getString(R.string.settings_infoTabShareCrashLog)))
                        }
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(file.name, color = foregroundText)
                        Text(stringResource(R.string.settings_infoTabCrashLogsDesc), color = primaryText, fontSize = 12.sp)
                    }
                    Icon(Icons.Default.Share, contentDescription = "Share", tint = accentColor)
                }
            }
        }
    }

    if (showUpdateDialog && updateInfo != null) {
        val updateAvailableTitle = stringResource(R.string.settings_updateAvailableTitle)
        val updateAvailableDesc = stringResource(R.string.settings_updateAvailableDesc, updateInfo!!.latestVersion)
        
        AlertDialog(
            onDismissRequest = { showUpdateDialog = false },
            containerColor = cardColor,
            titleContentColor = foregroundText,
            textContentColor = primaryText,
            title = { Text(updateAvailableTitle) },
            text = { Text(updateAvailableDesc) },
            confirmButton = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(updateInfo!!.releaseUrl))
                            context.startActivity(intent)
                            showUpdateDialog = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = accentColor)
                    ) {
                        Text(stringResource(R.string.settings_marketplaceUpdateBtn))
                    }
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { showUpdateDialog = false },
                        border = androidx.compose.foundation.BorderStroke(1.dp, primaryText.copy(alpha = 0.5f))
                    ) {
                        Text(stringResource(R.string.common_cancel), color = primaryText)
                    }
                }
            }
        )
    }
}

@Composable
fun SettingsSection(title: String, cardColor: Color, foregroundText: Color, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title.uppercase(),
            color = SharkordTheme.colors.primaryText.copy(alpha = 0.6f),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp,
            modifier = Modifier.padding(bottom = 8.dp, start = 6.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(cardColor)
                .border(1.dp, foregroundText.copy(alpha = 0.07f), RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            content()
        }
    }
}
