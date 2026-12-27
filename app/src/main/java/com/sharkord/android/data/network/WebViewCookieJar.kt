package com.sharkord.android.data.network

import android.util.Log
import android.webkit.CookieManager
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/**
 * Bridges Android's [CookieManager] (used by in-app [android.webkit.WebView]) with [okhttp3.OkHttpClient]
 * so cookies obtained when a user completes reverse-proxy authentication or a browser challenge
 * (e.g., Cloudflare Access, Authelia, Authentik, Pangolin) are sent on subsequent HTTP and WebSocket calls.
 */
class WebViewCookieJar : CookieJar {
    companion object {
        private const val TAG = "WebViewCookieJar"
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        try {
            val manager = CookieManager.getInstance()
            val urlStr = url.toString()
            cookies.forEach { cookie ->
                manager.setCookie(urlStr, cookie.toString())
            }
            manager.flush()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to save cookies to CookieManager: ${e.message}")
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        return try {
            val cookieHeader = CookieManager.getInstance().getCookie(url.toString())
            if (cookieHeader.isNullOrBlank()) return emptyList()
            cookieHeader.split(";").mapNotNull { pair ->
                val trimmed = pair.trim()
                val eqIndex = trimmed.indexOf('=')
                if (eqIndex <= 0) return@mapNotNull null
                val name = trimmed.substring(0, eqIndex).trim()
                val value = trimmed.substring(eqIndex + 1).trim()
                try {
                    Cookie.Builder()
                        .name(name)
                        .value(value)
                        .domain(url.host)
                        .build()
                } catch (_: Exception) {
                    null
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to load cookies from CookieManager: ${e.message}")
            emptyList()
        }
    }
}
