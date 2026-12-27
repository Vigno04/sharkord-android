package com.sharkord.android.ui.login

import com.sharkord.android.ui.theme.SharkordTheme
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sharkord.android.R
import com.sharkord.android.data.network.SharkordClient
import com.sharkord.android.ui.components.rememberAsyncImagePainter
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

@Composable
fun LoginScreen(
    onLoginSuccess: () -> Unit,
    viewModel: LoginViewModel = viewModel()
) {
    val context = LocalContext.current
    
    // synchronously check for a saved valid session on the very first frame
    // to prevent flashing of the login form/fields during auto-login transitions
    val hasSavedSession = remember(context) {
        SharkordClient.initialize(context)
        SharkordClient.session.hasValidSession()
    }
    
    // load saved URL on startup
    LaunchedEffect(Unit) {
        viewModel.initialize(context, onLoginSuccess)
    }

    androidx.activity.compose.BackHandler(enabled = viewModel.currentStep == LoginStep.FORGOT_PASSWORD) {
        viewModel.backToCredentials()
    }
    
    val bgColor = SharkordTheme.colors.bgColor
    val cardColor = SharkordTheme.colors.cardColor
    val primaryText = SharkordTheme.colors.primaryText
    val foregroundText = SharkordTheme.colors.foregroundText
    val accentColor = SharkordTheme.colors.accentColor

    // render a premium full-screen splash screen immediately during auto-login transitions
    if (!viewModel.hideSplashScreen && (hasSavedSession || viewModel.isAutoLoggingIn)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bgColor),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // show cached server logo if available in saved session
                val savedLogoUrl = remember(context) {
                    if (SharkordClient.session.hasValidSession()) SharkordClient.session.serverLogoUrl else null
                }
                val serverLogoPainter = rememberAsyncImagePainter(savedLogoUrl)
                serverLogoPainter?.let {
                    Image(
                        painter = it,
                        contentDescription = "Server Logo",
                        modifier = Modifier
                            .size(100.dp)
                            .clip(RoundedCornerShape(32.dp))
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                }

                if (!viewModel.showBiometricLaunchPrompt) {
                    CircularProgressIndicator(
                        color = accentColor,
                        modifier = Modifier.size(48.dp),
                        strokeWidth = 3.dp
                    )
                } else {
                    Spacer(modifier = Modifier.size(48.dp))
                }
                
                Spacer(modifier = Modifier.height(16.dp))
                
                val hostName = remember(context) {
                    SharkordClient.session.serverUrl
                        ?.removePrefix("https://")
                        ?.removePrefix("http://")
                        ?.substringBefore('/') 
                        ?: "Server"
                }
                Text(
                    text = "Connecting to $hostName...",
                    color = SharkordTheme.colors.primaryText.copy(alpha = 0.6f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        if (viewModel.showBiometricLaunchPrompt) {
            LaunchedEffect(Unit) {
                val activity = context as? FragmentActivity
                if (activity != null) {
                    val executor = ContextCompat.getMainExecutor(activity)
                    val biometricPrompt = BiometricPrompt(activity, executor,
                        object : BiometricPrompt.AuthenticationCallback() {
                            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                                super.onAuthenticationError(errorCode, errString)
                                viewModel.onBiometricLaunchCancel()
                            }

                            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                super.onAuthenticationSucceeded(result)
                                viewModel.onBiometricLaunchSuccess()
                            }
                        }
                    )
                    val promptInfo = BiometricPrompt.PromptInfo.Builder()
                        .setTitle(context.getString(com.sharkord.android.R.string.login_biometricUnlockTitle))
                        .setSubtitle(context.getString(com.sharkord.android.R.string.login_biometricUnlockSubtitle))
                        .setNegativeButtonText(context.getString(com.sharkord.android.R.string.settings_cancel))
                        .setAllowedAuthenticators(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK)
                        .build()
                    biometricPrompt.authenticate(promptInfo)
                } else {
                    viewModel.onBiometricLaunchCancel()
                }
            }
        }
        
        return
    }

    if (viewModel.showBiometricSavePrompt) {
        AlertDialog(
            onDismissRequest = { viewModel.onBiometricSaveAnswer(false) },
            title = { Text(stringResource(R.string.login_biometricSaveTitle), color = foregroundText) },
            text = { Text(stringResource(R.string.login_biometricSaveSubtitle), color = primaryText) },
            confirmButton = {
                TextButton(onClick = { viewModel.onBiometricSaveAnswer(true) }) {
                    Text(stringResource(R.string.common_yes), color = accentColor)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.onBiometricSaveAnswer(false) }) {
                    Text(stringResource(R.string.common_no), color = SharkordTheme.colors.primaryText.copy(alpha = 0.6f))
                }
            },
            containerColor = cardColor
        )
    }

    if (viewModel.showBiometricLaunchPrompt) {
        LaunchedEffect(Unit) {
            val activity = context as? FragmentActivity
            if (activity != null) {
                val executor = ContextCompat.getMainExecutor(activity)
                val biometricPrompt = BiometricPrompt(activity, executor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                            super.onAuthenticationError(errorCode, errString)
                            viewModel.onBiometricLaunchCancel()
                        }

                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            super.onAuthenticationSucceeded(result)
                            viewModel.onBiometricLaunchSuccess()
                        }
                    }
                )
                val promptInfo = BiometricPrompt.PromptInfo.Builder()
                    .setTitle(context.getString(com.sharkord.android.R.string.login_biometricUnlockTitle))
                    .setSubtitle(context.getString(com.sharkord.android.R.string.login_biometricUnlockSubtitle))
                    .setNegativeButtonText(context.getString(com.sharkord.android.R.string.settings_cancel))
                    .setAllowedAuthenticators(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK)
                    .build()
                biometricPrompt.authenticate(promptInfo)
            } else {
                viewModel.onBiometricLaunchCancel()
            }
        }
    }

    if (viewModel.showInsecureConnectionPrompt) {
        AlertDialog(
            onDismissRequest = { viewModel.onInsecureConnectionCancel() },
            title = { Text(stringResource(R.string.connect_unencryptedConnection), color = foregroundText) },
            text = { Text(stringResource(R.string.connect_unencryptedConnectionPrompt), color = primaryText) },
            confirmButton = {
                TextButton(onClick = { viewModel.onInsecureConnectionConfirm(context) }) {
                    Text(stringResource(R.string.connect_connectBtn), color = accentColor)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.onInsecureConnectionCancel() }) {
                    Text(stringResource(R.string.connect_cancel), color = SharkordTheme.colors.primaryText.copy(alpha = 0.6f))
                }
            },
            containerColor = cardColor
        )
    }

    val fieldShape = RoundedCornerShape(14.dp)
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = foregroundText,
        unfocusedTextColor = foregroundText,
        focusedContainerColor = bgColor.copy(alpha = 0.55f),
        unfocusedContainerColor = bgColor.copy(alpha = 0.4f),
        focusedLabelColor = accentColor,
        unfocusedLabelColor = primaryText.copy(alpha = 0.6f),
        focusedBorderColor = accentColor,
        unfocusedBorderColor = foregroundText.copy(alpha = 0.14f),
        cursorColor = accentColor
    )
    var passwordVisible by remember { mutableStateOf(false) }
    var serverGlowColor by remember { mutableStateOf<Color?>(null) }

    LaunchedEffect(viewModel.serverLogoUrl) {
        val url = viewModel.serverLogoUrl
        if (url.isNullOrBlank()) {
            serverGlowColor = null
        } else {
            val dominant = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                val entry = com.sharkord.android.ui.components.ImageCacheManager.loadImage(url)
                entry?.bitmap?.let { com.sharkord.android.utils.ColorUtils.extractDominantColor(it) }
            }
            serverGlowColor = dominant
        }
    }

    val animatedGlowColor by androidx.compose.animation.animateColorAsState(
        targetValue = serverGlowColor ?: accentColor,
        animationSpec = androidx.compose.animation.core.tween(700),
        label = "serverGlowColor"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
    ) {
        // Subtle ambient top glow linked to server logo color (fallback to theme accent)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(360.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            animatedGlowColor.copy(alpha = 0.24f),
                            Color.Transparent
                        ),
                        radius = 700f
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 12.dp)
        ) {
        if (viewModel.currentStep == LoginStep.CREDENTIALS || viewModel.currentStep == LoginStep.FORGOT_PASSWORD) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(cardColor.copy(alpha = 0.85f))
                        .border(1.dp, foregroundText.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                        .clickable {
                            if (viewModel.currentStep == LoginStep.FORGOT_PASSWORD) {
                                viewModel.backToCredentials()
                            } else {
                                viewModel.changeServer()
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(id = R.string.connect_changeServer),
                        tint = foregroundText,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (viewModel.currentStep == LoginStep.FORGOT_PASSWORD) {
                            stringResource(id = R.string.connect_backToLoginBtn)
                        } else {
                            viewModel.serverUrl.removePrefix("https://").removePrefix("http://").substringBefore('/')
                        },
                        color = foregroundText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                val serverLogoPainter = rememberAsyncImagePainter(viewModel.serverLogoUrl)
                serverLogoPainter?.let {
                    Image(
                        painter = it,
                        contentDescription = "Server Logo",
                        modifier = Modifier
                            .size(76.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .border(1.dp, foregroundText.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                }

                // title (Server Name or default "Sharkord")
                Text(
                    text = viewModel.serverName,
                    color = foregroundText,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                    textAlign = TextAlign.Center
                )
                
                // server Description (if present)
                viewModel.serverDescription?.let { desc ->
                    if (desc.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = desc,
                            color = SharkordTheme.colors.primaryText.copy(alpha = 0.65f),
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 3,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }
                
                Spacer(modifier = Modifier.height(24.dp))

                // form Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = cardColor
                    ),
                    border = BorderStroke(1.dp, foregroundText.copy(alpha = 0.08f)),
                    shape = RoundedCornerShape(24.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                    Text(
                        text = when (viewModel.currentStep) {
                            LoginStep.URL -> stringResource(id = R.string.connect_enterServerUrl)
                            LoginStep.CREDENTIALS -> stringResource(id = R.string.connect_connectBtn)
                            LoginStep.FORGOT_PASSWORD -> stringResource(id = R.string.connect_forgotPasswordTitle)
                            LoginStep.SAVE_RECOVERY_CODE -> stringResource(id = R.string.connect_saveRecoveryCodeTitle)
                        },
                        color = foregroundText,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.align(Alignment.Start)
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    if (viewModel.currentStep == LoginStep.URL) {

                        OutlinedTextField(
                            value = viewModel.serverUrl,
                            onValueChange = { viewModel.serverUrl = it },
                            label = { Text(stringResource(id = R.string.sidebar_server)) },
                            placeholder = { Text("https://demo.sharkord.com", color = SharkordTheme.colors.primaryText.copy(alpha = 0.45f)) },
                            leadingIcon = { Icon(Icons.Default.Public, contentDescription = null, tint = primaryText.copy(alpha = 0.8f)) },
                            shape = fieldShape,
                            colors = fieldColors,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        // error Message
                        viewModel.errorMessage?.let { error ->
                            Text(
                                text = error,
                                color = Color(0xFFEF4444),
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                        }

                        // next Button
                        Button(
                            onClick = { viewModel.onNextClick(context) },
                            enabled = !viewModel.isLoading,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentColor,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                        ) {
                            if (viewModel.isLoading) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    modifier = Modifier.size(22.dp),
                                    strokeWidth = 2.5.dp
                                )
                            } else {
                                Text(
                                    text = stringResource(id = R.string.connect_next),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                    } else if (viewModel.currentStep == LoginStep.FORGOT_PASSWORD) {
                        Text(
                            text = stringResource(id = R.string.connect_forgotPasswordDesc),
                            color = SharkordTheme.colors.primaryText.copy(alpha = 0.75f),
                            fontSize = 13.sp,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedTextField(
                            value = viewModel.identity,
                            onValueChange = { viewModel.identity = it },
                            label = { Text(stringResource(id = R.string.connect_identityLabel)) },
                            leadingIcon = { Icon(Icons.Default.Person, contentDescription = null, tint = primaryText.copy(alpha = 0.8f)) },
                            shape = fieldShape,
                            colors = fieldColors,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedTextField(
                            value = viewModel.recoveryCodeInput,
                            onValueChange = { viewModel.recoveryCodeInput = it },
                            label = { Text(stringResource(id = R.string.connect_recoveryCodeLabel)) },
                            leadingIcon = { Icon(Icons.Default.Key, contentDescription = null, tint = primaryText.copy(alpha = 0.8f)) },
                            shape = fieldShape,
                            colors = fieldColors,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedTextField(
                            value = viewModel.newPasswordInput,
                            onValueChange = { viewModel.newPasswordInput = it },
                            label = { Text(stringResource(id = R.string.settings_newPasswordLabel)) },
                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = primaryText.copy(alpha = 0.8f)) },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            shape = fieldShape,
                            colors = fieldColors,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedTextField(
                            value = viewModel.confirmNewPasswordInput,
                            onValueChange = { viewModel.confirmNewPasswordInput = it },
                            label = { Text(stringResource(id = R.string.settings_confirmNewPasswordLabel)) },
                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = primaryText.copy(alpha = 0.8f)) },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            shape = fieldShape,
                            colors = fieldColors,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        viewModel.errorMessage?.let { error ->
                            Text(
                                text = error,
                                color = Color(0xFFEF4444),
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                        }

                        Button(
                            onClick = { viewModel.onResetPasswordClick(context, onLoginSuccess) },
                            enabled = !viewModel.isLoading &&
                                viewModel.identity.isNotBlank() &&
                                viewModel.recoveryCodeInput.isNotBlank() &&
                                viewModel.newPasswordInput.isNotBlank() &&
                                viewModel.confirmNewPasswordInput.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentColor,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                        ) {
                            if (viewModel.isLoading) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    modifier = Modifier.size(22.dp),
                                    strokeWidth = 2.5.dp
                                )
                            } else {
                                Text(
                                    text = stringResource(id = R.string.connect_resetPasswordBtn),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        TextButton(
                            onClick = { viewModel.backToCredentials() },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(id = R.string.connect_backToLoginBtn),
                                color = accentColor
                            )
                        }
                    } else if (viewModel.currentStep == LoginStep.SAVE_RECOVERY_CODE) {
                        val clipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current
                        val code = viewModel.issuedRecoveryCode.orEmpty()

                        Text(
                            text = stringResource(id = R.string.connect_saveRecoveryCodeDesc),
                            color = SharkordTheme.colors.primaryText.copy(alpha = 0.8f),
                            fontSize = 13.sp,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(bgColor)
                                .padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = code,
                                color = foregroundText,
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                textAlign = TextAlign.Center
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedButton(
                            onClick = {
                                clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(code))
                                android.widget.Toast.makeText(
                                    context,
                                    context.getString(R.string.common_copied),
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(id = R.string.common_copy), color = accentColor)
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Button(
                            onClick = { viewModel.onRecoveryCodeSaved(context) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentColor,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                        ) {
                            Text(
                                text = stringResource(id = R.string.connect_savedRecoveryCodeBtn),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else {

                        // email / Identity Input
                        OutlinedTextField(
                            value = viewModel.identity,
                            onValueChange = { viewModel.identity = it },
                            label = { Text(stringResource(id = R.string.connect_identityLabel)) },
                            leadingIcon = { Icon(Icons.Default.Person, contentDescription = null, tint = primaryText.copy(alpha = 0.8f)) },
                            shape = fieldShape,
                            colors = fieldColors,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        // password Input
                        OutlinedTextField(
                            value = viewModel.password,
                            onValueChange = { viewModel.password = it },
                            label = { Text(stringResource(id = R.string.connect_passwordLabel)) },
                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = primaryText.copy(alpha = 0.8f)) },
                            trailingIcon = {
                                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                    Icon(
                                        imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = null,
                                        tint = primaryText.copy(alpha = 0.65f)
                                    )
                                }
                            },
                            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            shape = fieldShape,
                            colors = fieldColors,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        // switch button to save login (Login automatically)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { viewModel.autoLogin = !viewModel.autoLogin }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Switch(
                                checked = viewModel.autoLogin,
                                onCheckedChange = { viewModel.autoLogin = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = foregroundText,
                                    checkedTrackColor = accentColor.copy(alpha = 0.6f),
                                    uncheckedThumbColor = SharkordTheme.colors.primaryText.copy(alpha = 0.6f),
                                    uncheckedTrackColor = Color.Black.copy(alpha = 0.3f)
                                )
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = stringResource(id = R.string.connect_autoLoginLabel),
                                color = foregroundText,
                                fontSize = 14.sp
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // error Message
                        viewModel.errorMessage?.let { error ->
                            Text(
                                text = error,
                                color = Color(0xFFEF4444),
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                        }

                        // login Button Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = { viewModel.onLoginClick(context, onLoginSuccess) },
                                enabled = !viewModel.isLoading,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = accentColor,
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                            ) {
                                if (viewModel.isLoading) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        modifier = Modifier.size(22.dp),
                                        strokeWidth = 2.5.dp
                                    )
                                } else {
                                    Text(
                                        text = stringResource(id = R.string.connect_connectBtn),
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            if (SharkordClient.session.hasBiometricCredentials() && viewModel.isBiometricSupported(context)) {
                                Spacer(modifier = Modifier.width(12.dp))
                                IconButton(
                                    onClick = {
                                        val activity = context as? FragmentActivity
                                        if (activity != null) {
                                            val executor = ContextCompat.getMainExecutor(activity)
                                            val biometricPrompt = BiometricPrompt(activity, executor,
                                                object : BiometricPrompt.AuthenticationCallback() {
                                                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                                                        super.onAuthenticationError(errorCode, errString)
                                                        if (errorCode != BiometricPrompt.ERROR_USER_CANCELED && errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON) {
                                                            viewModel.errorMessage = errString.toString()
                                                        }
                                                    }

                                                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                                        super.onAuthenticationSucceeded(result)
                                                        val creds = SharkordClient.session.getBiometricCredentials()
                                                        if (creds != null) {
                                                            viewModel.identity = creds.first
                                                            viewModel.password = creds.second
                                                            viewModel.onLoginClick(context, onLoginSuccess, isBiometric = true)
                                                        }
                                                    }
                                                }
                                            )
                                            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                                                .setTitle(context.getString(com.sharkord.android.R.string.login_biometricLoginTitle))
                                                .setSubtitle(context.getString(com.sharkord.android.R.string.login_biometricLoginSubtitle))
                                                .setNegativeButtonText(context.getString(com.sharkord.android.R.string.settings_cancel))
                                                .setAllowedAuthenticators(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK)
                                                .build()
                                            biometricPrompt.authenticate(promptInfo)
                                        }
                                    },
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(bgColor.copy(alpha = 0.6f))
                                        .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Fingerprint,
                                        contentDescription = "Login with Fingerprint",
                                        tint = accentColor,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        TextButton(
                            onClick = { viewModel.openForgotPassword() },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) {
                            Text(
                                text = stringResource(id = R.string.connect_forgotPasswordLink),
                                color = accentColor,
                                fontSize = 13.sp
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
