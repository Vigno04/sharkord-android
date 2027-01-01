package com.sharkord.android.data.network

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import com.sharkord.android.data.session.SessionManager
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow

// lightweight facade that provides access to the Sharkord networking layer
// usage:
// ```
// sharkordClient.initialize(context)
// val info = SharkordClient.http.fetchServerInfo(url)
// sharkordClient.webSocket.connect(url, token)
// ```
object SharkordClient {

    // Optional User-Agent captured from in-app WebView when completing reverse-proxy / browser verification,
    // so session cookies bound to the WebView User-Agent remain valid on OkHttp requests.
    @Volatile
    var webViewUserAgent: String? = null

    // shared OkHttpClient instance with appropriate timeouts, keepalive, and WebView cookie bridge
    // note: readTimeout and writeTimeout are set to 0 (disabled) to prevent the WebSocket
    // reader from timing out during prolonged idle periods
    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(WebViewCookieJar())
        .addInterceptor { chain ->
            val ua = webViewUserAgent
            val request = if (!ua.isNullOrBlank() && chain.request().header("User-Agent") == null) {
                chain.request().newBuilder().header("User-Agent", ua).build()
            } else {
                chain.request()
            }
            val response = chain.proceed(request)

            // Detect reverse-proxy SSO / CAPTCHA / auth gates on ANY request to the active Sharkord server
            val serverBase = currentServerUrl
            val serverHost = serverBase?.let {
                try { it.toUri().host } catch (_: Exception) { null }
            }
            val reqHost = request.url.host
            val isServerRequest = !serverHost.isNullOrBlank() && reqHost.equals(serverHost, ignoreCase = true)
            val isWsUpgrade = request.header("Upgrade").equals("websocket", ignoreCase = true)

            if (isServerRequest && !isWsUpgrade) {
                val contentType = response.header("Content-Type").orEmpty()
                val isHtml = contentType.contains("text/html", ignoreCase = true)
                val isProxyStatus = response.code in listOf(401, 403, 407, 503)
                val isNonJsonAuthBlock = isProxyStatus && !contentType.contains("application/json", ignoreCase = true)

                if ((isHtml && response.code in listOf(200, 302, 401, 403, 407, 429, 503)) || isNonJsonAuthBlock) {
                    requestProxyAuth(serverBase) {
                        webSocket.forceReconnect()
                    }
                }
            }

            response
        }
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .writeTimeout(0, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    // http REST API client for /login, /info, etc
    val http: SharkordHttpClient = SharkordHttpClient(okHttpClient)

    // webSocket manager for tRPC connection lifecycle
    val webSocket: WebSocketManager = WebSocketManager(okHttpClient)

    // voice engine managing mediasoup WebRTC pipeline
    lateinit var voiceEngine: VoiceEngine
        private set

    val isVoiceEngineInitialized: Boolean
        get() = this::voiceEngine.isInitialized

    // session/preferences manager. Initialized lazily via [initialize]
    lateinit var session: SessionManager
        private set

    // global application context, initialized lazily
    lateinit var applicationContext: Context
        private set

    // current server URL (kept in memory for convenience during a session)
    // this is the canonical source during an active session
    var currentServerUrl: String? = null

    // current auth token (kept in memory for the active session)
    var currentToken: String? = null

    // current server logo URL (derived from /info response + server URL)
    // exposed as a Compose reactive state so components automatically recompose when updated
    var currentServerLogoUrl: String? by mutableStateOf(null)

    val currentUserId: Int?
        get() = webSocket.serverData.replayCache.firstOrNull()?.ownUserId

    fun getFileUrl(file: com.sharkord.android.data.model.FileInfo?): String? {
        if (file == null || file.name == null) return null
        val baseUrl = "$currentServerUrl/public/${android.net.Uri.encode(file.name)}"
        if (file.accessToken != null) {
            val urlWithToken = "$baseUrl?accessToken=${file.accessToken}"
            return if (file.accessTokenExpiresAt != null) {
                "$urlWithToken&expires=${file.accessTokenExpiresAt}"
            } else {
                urlWithToken
            }
        }
        return baseUrl
    }

    // tracks the currently visible channel id in the UI, used to suppress foreground notifications
    val activeChannelId = MutableStateFlow<Int?>(null)

    // emits channel IDs that have been explicitly marked as read by the user (e.g. via notification)
    val channelReadEvents = kotlinx.coroutines.flow.MutableSharedFlow<Int>(extraBufferCapacity = 64)

    // Global in-app proxy / SSO / challenge verification state observed by MainActivity
    private val _proxyAuthUrl = MutableStateFlow<String?>(null)
    val proxyAuthUrl: kotlinx.coroutines.flow.StateFlow<String?> = _proxyAuthUrl
    @Volatile
    private var pendingAfterProxyAuth: (() -> Unit)? = null

    fun requestProxyAuth(url: String, onCompleted: () -> Unit) {
        if (_proxyAuthUrl.value != null) return
        pendingAfterProxyAuth = onCompleted
        _proxyAuthUrl.value = url
    }

    fun completeProxyAuth() {
        try {
            android.webkit.CookieManager.getInstance().flush()
        } catch (_: Exception) {}
        _proxyAuthUrl.value = null
        val retry = pendingAfterProxyAuth
        pendingAfterProxyAuth = null
        retry?.invoke()
    }

    fun cancelProxyAuth() {
        _proxyAuthUrl.value = null
        pendingAfterProxyAuth = null
    }

    /**
     * Initializes all client services with the same application on the first call.
     * @param context The application itself or a context that provides it.
     */
    fun initialize(context: Context) {
        if (this::applicationContext.isInitialized) return
        val application = if (context is Application) context else context.applicationContext
        require(application is Application) { "SharkordClient requires an Application context" }
        applicationContext = application
        session = SessionManager(application)
        voiceEngine = VoiceEngine(application, webSocket)
        com.sharkord.android.utils.NotificationHelper.createNotificationChannel(application)
    }

    // clears all in-memory state. Call on logout
    fun clearState() {
        currentServerUrl = null
        currentToken = null
        currentServerLogoUrl = null
        webSocket.disconnect()
        
        try {
            val intent = android.content.Intent(applicationContext, VoiceService::class.java)
            applicationContext.stopService(intent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}

