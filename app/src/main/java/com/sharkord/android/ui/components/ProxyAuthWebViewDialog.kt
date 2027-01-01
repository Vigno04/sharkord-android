package com.sharkord.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sharkord.android.R
import com.sharkord.android.data.network.SharkordClient
import com.sharkord.android.ui.theme.SharkordTheme
import kotlinx.coroutines.launch

@Composable
fun ProxyAuthWebViewDialog(
    url: String,
    onDone: () -> Unit,
    onCancel: () -> Unit
) {
    val bgColor = SharkordTheme.colors.bgColor
    val cardColor = SharkordTheme.colors.cardColor
    val foregroundText = SharkordTheme.colors.foregroundText
    val primaryText = SharkordTheme.colors.primaryText
    val accentColor = SharkordTheme.colors.accentColor

    var isPageLoading by remember { mutableStateOf(true) }
    var currentDisplayUrl by remember { mutableStateOf(url) }
    var completed by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    val targetUri = remember(url) { try { android.net.Uri.parse(url) } catch (_: Exception) { null } }
    val targetHost = targetUri?.host
    val serverRootUrl = remember(url) {
        if (targetUri != null && !targetUri.scheme.isNullOrBlank() && !targetUri.authority.isNullOrBlank()) {
            "${targetUri.scheme}://${targetUri.authority}"
        } else {
            SharkordClient.currentServerUrl ?: url
        }
    }

    fun finishOnce() {
        if (completed) return
        completed = true
        onDone()
    }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(bgColor)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(cardColor)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(onClick = onCancel) {
                    Text(stringResource(R.string.common_cancel), color = primaryText.copy(alpha = 0.8f))
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = stringResource(R.string.connect_proxyAuthTitle),
                        color = foregroundText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = currentDisplayUrl.removePrefix("https://").removePrefix("http://").substringBefore('/'),
                        color = primaryText.copy(alpha = 0.6f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    onClick = { finishOnce() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(stringResource(R.string.connect_proxyAuthDone), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Text(
                text = stringResource(R.string.connect_proxyAuthHint),
                color = primaryText.copy(alpha = 0.75f),
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(cardColor.copy(alpha = 0.65f))
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            )

            if (isPageLoading) {
                LinearProgressIndicator(
                    color = accentColor,
                    trackColor = cardColor,
                    modifier = Modifier.fillMaxWidth().height(2.dp)
                )
            }

            AndroidView(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                factory = { ctx ->
                    android.webkit.WebView(ctx).apply {
                        val cookieManager = android.webkit.CookieManager.getInstance()
                        cookieManager.setAcceptCookie(true)
                        cookieManager.setAcceptThirdPartyCookies(this, true)

                        // Reverse-proxy SSO and CAPTCHA pages may require JavaScript to complete verification.
                        @Suppress("SetJavaScriptEnabled")
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        SharkordClient.webViewUserAgent = settings.userAgentString

                        webViewClient = object : android.webkit.WebViewClient() {
                            override fun onPageStarted(
                                view: android.webkit.WebView?,
                                pageUrl: String?,
                                favicon: android.graphics.Bitmap?
                            ) {
                                isPageLoading = true
                                if (!pageUrl.isNullOrBlank()) currentDisplayUrl = pageUrl
                            }

                            override fun onPageFinished(view: android.webkit.WebView?, pageUrl: String?) {
                                isPageLoading = false
                                if (!pageUrl.isNullOrBlank()) currentDisplayUrl = pageUrl
                                try {
                                    cookieManager.flush()
                                } catch (_: Exception) {}

                                // Auto-detect resolution when redirected back to the target Sharkord host:
                                // verify /info succeeds with the flushed WebView cookies before auto-closing.
                                val pageHost = try {
                                    pageUrl?.let { android.net.Uri.parse(it).host }
                                } catch (_: Exception) { null }
                                if (!completed && !targetHost.isNullOrBlank() && pageHost.equals(targetHost, ignoreCase = true)) {
                                    coroutineScope.launch {
                                        val check = SharkordClient.http.fetchServerInfo(serverRootUrl)
                                        if (check.isSuccess) {
                                            finishOnce()
                                        }
                                    }
                                }
                            }
                        }

                        loadUrl(url)
                    }
                }
            )
        }
    }
}
