package com.sharkord.android.data.network

import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import okhttp3.Call
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * Shared media networking and disk-cache helpers backed by [SharkordClient.okHttpClient]
 * so ExoPlayer and [android.media.MediaMetadataRetriever] send the same WebView proxy/SSO
 * cookies and User-Agent as image and API requests, and replaying or seeking back to the
 * start serves immediately from disk cache without re-downloading.
 */
object SharkordMediaDataSource {
    private const val MAX_CACHE_BYTES = 128L * 1024L * 1024L

    private val mediaHttpClient: Call.Factory by lazy {
        SharkordClient.okHttpClient.newBuilder()
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    @UnstableApi
    @Volatile
    private var mediaCache: SimpleCache? = null

    @UnstableApi
    private fun getOrCreateCache(context: Context): SimpleCache {
        mediaCache?.let { return it }
        return synchronized(this) {
            mediaCache?.let { return it }
            val appContext = context.applicationContext
            val cacheDir = File(appContext.cacheDir, "media_cache")
            val evictor = LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES)
            val databaseProvider = StandaloneDatabaseProvider(appContext)
            SimpleCache(cacheDir, evictor, databaseProvider).also { mediaCache = it }
        }
    }

    /**
     * Builds `Cookie` and `User-Agent` headers for [url] to pass to Android APIs such as
     * [android.media.MediaMetadataRetriever.setDataSource].
     */
    fun buildMediaHeaders(url: String): HashMap<String, String> {
        val headers = HashMap<String, String>()
        try {
            val cookie = CookieManager.getInstance().getCookie(url)
            if (!cookie.isNullOrBlank()) {
                headers["Cookie"] = cookie
            }
        } catch (_: Exception) {
        }
        val ua = SharkordClient.webViewUserAgent
        if (!ua.isNullOrBlank()) {
            headers["User-Agent"] = ua
        }
        return headers
    }

    @UnstableApi
    fun createDataSourceFactory(context: Context? = null): DataSource.Factory {
        val upstreamFactory = DataSource.Factory {
            SharkordOkHttpDataSource(mediaHttpClient)
        }
        val ctx = context ?: runCatching { SharkordClient.applicationContext }.getOrNull()
        return if (ctx != null) {
            CacheDataSource.Factory()
                .setCache(getOrCreateCache(ctx))
                .setUpstreamDataSourceFactory(upstreamFactory)
                .setCacheKeyFactory { dataSpec ->
                    dataSpec.key ?: dataSpec.uri.buildUpon().clearQuery().build().toString()
                }
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        } else {
            upstreamFactory
        }
    }
}

@UnstableApi
private class SharkordOkHttpDataSource(
    private val callFactory: Call.Factory
) : BaseDataSource(/* isNetwork = */ true) {

    private var dataSpec: DataSpec? = null
    private var response: Response? = null
    private var responseByteStream: InputStream? = null
    private var opened = false
    private var bytesRemaining = 0L

    override fun open(dataSpec: DataSpec): Long {
        this.dataSpec = dataSpec
        transferInitializing(dataSpec)

        val requestBuilder = Request.Builder().url(dataSpec.uri.toString())
        dataSpec.httpRequestHeaders.forEach { (key, value) ->
            requestBuilder.header(key, value)
        }
        if (dataSpec.position != 0L || dataSpec.length != C.LENGTH_UNSET.toLong()) {
            val rangeEnd = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
                (dataSpec.position + dataSpec.length - 1).toString()
            } else {
                ""
            }
            requestBuilder.header("Range", "bytes=${dataSpec.position}-$rangeEnd")
        }

        val executed = try {
            callFactory.newCall(requestBuilder.build()).execute()
        } catch (e: IOException) {
            throw HttpDataSource.HttpDataSourceException.createForIOException(
                e,
                dataSpec,
                HttpDataSource.HttpDataSourceException.TYPE_OPEN
            )
        }

        response = executed
        val code = executed.code
        val contentType = executed.header("Content-Type").orEmpty()

        if (!executed.isSuccessful) {
            closeQuietly()
            throw HttpDataSource.InvalidResponseCodeException(
                code,
                executed.message,
                null,
                executed.headers.toMultimap(),
                dataSpec,
                ByteArray(0)
            )
        }

        if (contentType.contains("text/html", ignoreCase = true)) {
            closeQuietly()
            throw HttpDataSource.HttpDataSourceException(
                "Server returned HTML instead of media stream (authentication may be required).",
                dataSpec,
                PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
                HttpDataSource.HttpDataSourceException.TYPE_OPEN
            )
        }

        val body = executed.body
        responseByteStream = body.byteStream()
        val contentLength = body.contentLength()

        // If the server returned 200 instead of 206 for a ranged request, skip ahead manually.
        if (code == 200 && dataSpec.position > 0L) {
            var remainingToSkip = dataSpec.position
            val stream = responseByteStream!!
            val skipBuffer = ByteArray(4096)
            while (remainingToSkip > 0L) {
                val read = stream.read(skipBuffer, 0, minOf(remainingToSkip, skipBuffer.size.toLong()).toInt())
                if (read == -1) break
                remainingToSkip -= read
            }
        }

        bytesRemaining = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            contentLength != -1L && code == 200 -> (contentLength - dataSpec.position).coerceAtLeast(0L)
            contentLength != -1L -> contentLength
            else -> C.LENGTH_UNSET.toLong()
        }

        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT

        val bytesToRead = if (bytesRemaining == C.LENGTH_UNSET.toLong()) {
            length
        } else {
            minOf(bytesRemaining, length.toLong()).toInt()
        }

        val read = try {
            responseByteStream?.read(buffer, offset, bytesToRead) ?: C.RESULT_END_OF_INPUT
        } catch (e: IOException) {
            throw HttpDataSource.HttpDataSourceException.createForIOException(
                e,
                dataSpec!!,
                HttpDataSource.HttpDataSourceException.TYPE_READ
            )
        }

        if (read == -1) return C.RESULT_END_OF_INPUT
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
            bytesRemaining -= read
        }
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = response?.request?.url?.toString()?.toUri() ?: dataSpec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = response?.headers?.toMultimap() ?: emptyMap()

    override fun close() {
        closeQuietly()
        if (opened) {
            opened = false
            transferEnded()
        }
        dataSpec = null
    }

    private fun closeQuietly() {
        try {
            responseByteStream?.close()
        } catch (_: Exception) {
        }
        try {
            response?.close()
        } catch (_: Exception) {
        }
        responseByteStream = null
        response = null
    }
}
