package com.sharkord.android.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import com.sharkord.android.R
import com.sharkord.android.data.network.SharkordClient
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import android.util.LruCache
import androidx.core.graphics.get
import androidx.core.graphics.scale
import kotlin.math.roundToInt

// shared image loading composables
// extracted from LoginScreen and HomeScreen to fix the cross-package
// dependency where HomeScreen imported from the login package

// represents a cached image with decoded bitmap and optional raw file for animated GIF/WebP playback
data class ImageCacheEntry(
    val bitmap: Bitmap,
    val animatedFile: java.io.File? = null
)

// Compose Painter backed by Android's native AnimatedImageDrawable (API 28+).
// Must be passed through remember(...) so RememberObserver starts/stops playback with composition lifecycle.
class AnimatedDrawablePainter(
    private val drawable: AnimatedImageDrawable
) : Painter(), RememberObserver {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var drawTick by mutableIntStateOf(0)

    private val callback = object : Drawable.Callback {
        override fun invalidateDrawable(who: Drawable) {
            drawTick++
        }

        override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) {
            mainHandler.postAtTime(what, who, `when`)
        }

        override fun unscheduleDrawable(who: Drawable, what: Runnable) {
            mainHandler.removeCallbacks(what, who)
        }
    }

    override val intrinsicSize: Size
        get() {
            val w = drawable.intrinsicWidth
            val h = drawable.intrinsicHeight
            return if (w > 0 && h > 0) Size(w.toFloat(), h.toFloat()) else Size.Unspecified
        }

    override fun onRemembered() {
        drawable.callback = callback
        drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
        drawable.start()
    }

    override fun onForgotten() {
        drawable.stop()
        drawable.callback = null
        mainHandler.removeCallbacksAndMessages(drawable)
    }

    override fun onAbandoned() {
        onForgotten()
    }

    override fun applyAlpha(alpha: Float): Boolean {
        drawable.alpha = (alpha * 255).roundToInt().coerceIn(0, 255)
        return true
    }

    override fun applyColorFilter(colorFilter: ColorFilter?): Boolean {
        drawable.colorFilter = colorFilter?.asAndroidColorFilter()
        return true
    }

    override fun DrawScope.onDraw() {
        // Read drawTick so Compose redraws on every animation frame
        @Suppress("UNUSED_VARIABLE")
        val tick = drawTick
        drawIntoCanvas { canvas ->
            drawable.setBounds(0, 0, size.width.roundToInt(), size.height.roundToInt())
            drawable.draw(canvas.nativeCanvas)
        }
    }
}

internal object AnimatedImageDetector {
    fun isAnimatedBytes(header: ByteArray, length: Int = header.size): Boolean {
        if (length < 6) return false
        // GIF87a or GIF89a
        if (header[0] == 'G'.code.toByte() &&
            header[1] == 'I'.code.toByte() &&
            header[2] == 'F'.code.toByte() &&
            header[3] == '8'.code.toByte() &&
            (header[4] == '7'.code.toByte() || header[4] == '9'.code.toByte()) &&
            header[5] == 'a'.code.toByte()
        ) {
            return true
        }
        // Animated WebP: RIFF....WEBPVP8X with animation flag (bit 1 of byte 20)
        if (length >= 21 &&
            header[0] == 'R'.code.toByte() &&
            header[1] == 'I'.code.toByte() &&
            header[2] == 'F'.code.toByte() &&
            header[3] == 'F'.code.toByte() &&
            header[8] == 'W'.code.toByte() &&
            header[9] == 'E'.code.toByte() &&
            header[10] == 'B'.code.toByte() &&
            header[11] == 'P'.code.toByte() &&
            header[12] == 'V'.code.toByte() &&
            header[13] == 'P'.code.toByte() &&
            header[14] == '8'.code.toByte() &&
            header[15] == 'X'.code.toByte() &&
            (header[20].toInt() and 0x02) != 0
        ) {
            return true
        }
        return false
    }

    fun isAnimatedFile(file: java.io.File): Boolean {
        if (!file.exists() || file.length() < 6L) return false
        return try {
            val header = ByteArray(24)
            val read = java.io.FileInputStream(file).use { it.read(header) }
            isAnimatedBytes(header, read)
        } catch (_: Exception) {
            false
        }
    }
}

// centralized thread-safe image loader manager that provides in-memory caching,
// request deduplication, and rate-limiting to avoid redundant network requests
object ImageCacheManager {
    private const val TAG = "ImageCacheManager"
    
    private val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024).toInt()
    private val cacheSizeKb = maxMemoryKb / 4

    private val cache = object : LruCache<String, ImageCacheEntry>(cacheSizeKb) {
        override fun sizeOf(key: String, value: ImageCacheEntry): Int {
            return value.bitmap.byteCount / 1024
        }
    }
    private val inFlight = ConcurrentHashMap<String, Deferred<ImageCacheEntry?>>()
    private val failedUrls = ConcurrentHashMap<String, Long>()
    private const val FAILED_URL_TTL_MS = 5 * 60 * 1000L
    private val mutex = Mutex()

    fun isKnownFailure(url: String): Boolean {
        val failedAt = failedUrls[url] ?: return false
        if (System.currentTimeMillis() - failedAt < FAILED_URL_TTL_MS) return true
        failedUrls.remove(url)
        return false
    }

    private fun isUnsupportedImageUrl(url: String): Boolean =
        url.contains("data:image/svg", ignoreCase = true) ||
            url.contains("data%3Aimage%2Fsvg", ignoreCase = true)

    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private var hasTrimmedDiskCache = false

    private fun calculateInSampleSize(options: BitmapFactory.Options, reqWidth: Int, reqHeight: Int): Int {
        val (height: Int, width: Int) = options.outHeight to options.outWidth
        var inSampleSize = 1

        if (height > reqHeight || width > reqWidth) {
            val halfHeight: Int = height / 2
            val halfWidth: Int = width / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    /**
     * Builds a stable cache key that strips rotating `accessToken`/`expires` query params
     * on `/public/` file URLs while preserving `/media-proxy?url=...` query params.
     */
    internal fun stableCacheKey(url: String): String {
        val qIdx = url.indexOf('?')
        if (qIdx == -1) return url
        val pathPart = url.substring(0, qIdx)
        return if (pathPart.contains("/public/", ignoreCase = true) && !pathPart.contains("/media-proxy", ignoreCase = true)) {
            pathPart
        } else {
            url
        }
    }

    internal fun getDiskCacheFile(url: String): java.io.File {
        // use a simple hash to generate a safe filename
        val key = stableCacheKey(url)
        val fileName = key.hashCode().toString() + ".img_cache"
        val cacheDir = java.io.File(SharkordClient.applicationContext.cacheDir, "images")
        if (!cacheDir.exists()) cacheDir.mkdirs()
        return java.io.File(cacheDir, fileName)
    }

    // loads an image from the network or returns a cached one if it was loaded recently
    suspend fun loadImage(url: String): ImageCacheEntry? {
        if (url.isBlank() || !url.startsWith("http", ignoreCase = true)) return null
        if (isUnsupportedImageUrl(url) || isKnownFailure(url)) return null

        if (!hasTrimmedDiskCache) {
            hasTrimmedDiskCache = true
            com.sharkord.android.utils.DiskCacheManager.trim(SharkordClient.applicationContext)
        }

        val memKey = stableCacheKey(url)
        val cached = cache.get(memKey)
        if (cached != null) {
            return cached
        }

        // de-duplicate in-flight requests for the exact same URL
        val deferred = mutex.withLock {
            inFlight[url] ?: scope.async {
                try {
                    val diskFile = getDiskCacheFile(url)
                    val fullDiskFile = getDiskCacheFile("full_$url")
                    if (diskFile.exists() && diskFile.length() > 0) {
                        // update last modified time to keep it fresh for LRU disk eviction
                        diskFile.setLastModified(System.currentTimeMillis())

                        val animatedSource = when {
                            AnimatedImageDetector.isAnimatedFile(diskFile) -> diskFile
                            AnimatedImageDetector.isAnimatedFile(fullDiskFile) -> {
                                fullDiskFile.setLastModified(System.currentTimeMillis())
                                fullDiskFile
                            }
                            else -> null
                        }

                        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(diskFile.absolutePath, options)
                        options.inSampleSize = calculateInSampleSize(options, 400, 400)
                        options.inJustDecodeBounds = false
                        val bmp = BitmapFactory.decodeFile(diskFile.absolutePath, options)
                        if (bmp != null) {
                            Log.d(TAG, "Loaded image from disk cache: $url")
                            val entry = ImageCacheEntry(bitmap = bmp, animatedFile = animatedSource)
                            cache.put(memKey, entry)
                            return@async entry
                        } else {
                            diskFile.delete() // Invalid cache file, delete it
                        }
                    }

                    Log.d(TAG, "Requesting image download from: $url")
                    val tempFile = java.io.File(diskFile.absolutePath + ".tmp")
                    val success = com.sharkord.android.data.network.ParallelDownloader.downloadFile(SharkordClient.okHttpClient, url, tempFile)
                    
                    if (success) {
                        // Store the full size image too so we don't need to re-download it
                        try {
                            if (!fullDiskFile.exists()) {
                                tempFile.copyTo(fullDiskFile, overwrite = true)
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to copy tempFile to fullDiskFile: ${e.message}")
                        }

                        val isAnimated = AnimatedImageDetector.isAnimatedFile(tempFile)
                        val bmp = if (isAnimated) {
                            // Preserve raw animated GIF/WebP bytes on disk instead of compressing to static WebP
                            try {
                                tempFile.copyTo(diskFile, overwrite = true)
                            } catch (e: Exception) {
                                Log.e(TAG, "Failed to save animated image to disk: ${e.message}")
                            }
                            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            BitmapFactory.decodeFile(diskFile.absolutePath, options)
                            options.inSampleSize = calculateInSampleSize(options, 400, 400)
                            options.inJustDecodeBounds = false
                            BitmapFactory.decodeFile(diskFile.absolutePath, options)
                        } else {
                            processAndSaveImage(diskFile, tempFile, null, 400, 100)
                        }
                        tempFile.delete()
                        
                        if (bmp != null) {
                            Log.d(TAG, "Successfully downloaded and processed image from $url")
                            failedUrls.remove(url)
                            val entry = ImageCacheEntry(bitmap = bmp, animatedFile = if (isAnimated) diskFile else null)
                            cache.put(memKey, entry)
                            entry
                        } else {
                            Log.e(TAG, "Failed to decode/process bitmap from downloaded file for $url")
                            failedUrls[url] = System.currentTimeMillis()
                            null
                        }
                    } else {
                        Log.e(TAG, "Failed to download image $url")
                        failedUrls[url] = System.currentTimeMillis()
                        tempFile.delete()
                        null
                    }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    Log.e(TAG, "Exception thrown while loading image from $url: ${e.message}", e)
                    failedUrls[url] = System.currentTimeMillis()
                    null
                } finally {
                    mutex.withLock {
                        inFlight.remove(url)
                    }
                }
            }.also { inFlight[url] = it }
        }

        return try {
            val result = deferred.await()
            result ?: cache.get(memKey)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            cache.get(memKey)
        }
    }

    // extracts and caches a thumbnail frame from a remote video
    suspend fun loadVideoThumbnail(videoUrl: String): Bitmap? {
        if (videoUrl.isBlank() || !videoUrl.startsWith("http", ignoreCase = true)) return null
        val memKey = stableCacheKey(videoUrl)
        val cached = cache.get(memKey)
        if (cached != null) {
            return cached.bitmap
        }
        
        return withContext(Dispatchers.IO) {
            val diskFile = getDiskCacheFile(videoUrl)
            if (diskFile.exists() && diskFile.length() > 0) {
                diskFile.setLastModified(System.currentTimeMillis())
                val bmp = BitmapFactory.decodeFile(diskFile.absolutePath)
                if (bmp != null) {
                    val entry = ImageCacheEntry(bmp)
                    cache.put(memKey, entry)
                    return@withContext bmp
                } else {
                    diskFile.delete()
                }
            }

            var retriever: android.media.MediaMetadataRetriever? = null
            var tempFile: java.io.File? = null
            try {
                Log.d(TAG, "Retrieving video thumbnail from: $videoUrl")
                
                retriever = android.media.MediaMetadataRetriever()
                var bmp: Bitmap? = null
                
                // 1. Check if we already have the full video downloaded in the cache
                val fileName = videoUrl.substringAfterLast("/")
                val appCacheDir = SharkordClient.applicationContext.cacheDir
                val localFullVideo = appCacheDir.listFiles()?.find { it.name.startsWith("shared_${fileName}_") }
                
                if (localFullVideo != null && localFullVideo.exists() && localFullVideo.length() > 0) {
                    try {
                        retriever.setDataSource(localFullVideo.absolutePath)
                        bmp = retriever.frameAtTime ?: retriever.getFrameAtTime(0, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        if (bmp != null) Log.d(TAG, "Generated thumbnail from fully cached video file")
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed to read cached full video file", e)
                    }
                }
                
                // 2. If no full file (or failed), try partial download
                if (bmp == null) {
                    tempFile = java.io.File(diskFile.absolutePath + ".tmp")
                    val success = com.sharkord.android.data.network.ParallelDownloader.downloadPartial(
                        SharkordClient.okHttpClient, videoUrl, tempFile, 5 * 1024 * 1024
                    )
                    
                    if (success && tempFile.exists()) {
                        try {
                            retriever.release()
                            retriever = android.media.MediaMetadataRetriever()
                            retriever.setDataSource(tempFile.absolutePath)
                            bmp = retriever.frameAtTime ?: retriever.getFrameAtTime(0, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        } catch (e: Exception) {
                            Log.w(TAG, "Failed to read partial file", e)
                        }
                    }
                }

                // 3. If partial download also fails, fallback to network stream
                if (bmp == null) {
                    try {
                        // The partial file may be missing the moov atom if it's at the end of the file.
                        // Fallback to letting MediaMetadataRetriever handle the network stream directly.
                        retriever.release()
                        retriever = android.media.MediaMetadataRetriever()
                        val safeVideoUrl = videoUrl.replace(" ", "%20")
                        val headers = com.sharkord.android.data.network.SharkordMediaDataSource.buildMediaHeaders(safeVideoUrl)
                        retriever.setDataSource(safeVideoUrl, headers)
                        bmp = retriever.frameAtTime ?: retriever.getFrameAtTime(0, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to retrieve frame from network URL: ${e.message}")
                    }
                }
                if (bmp != null) {
                    val finalBmp = processAndSaveImage(diskFile, null, bmp, 400, 100)
                    if (finalBmp != null) {
                        Log.d(TAG, "Successfully generated video thumbnail for $videoUrl")
                        val entry = ImageCacheEntry(finalBmp)
                        cache.put(memKey, entry)
                        finalBmp
                    } else {
                        Log.e(TAG, "Failed to save video thumbnail for $videoUrl")
                        null
                    }
                } else {
                    Log.e(TAG, "Could not extract any frame for video thumbnail: $videoUrl")
                    null
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.e(TAG, "Failed to retrieve video thumbnail for $videoUrl: ${e.message}")
                null
            } finally {
                try {
                    retriever?.release()
                } catch (_: Exception) {}
                tempFile?.delete()
            }
        }
    }

    // retrieves an image from the cache synchronously, avoiding loading states if it already exists
    fun getCachedImage(url: String): ImageCacheEntry? {
        return cache.get(stableCacheKey(url))
    }

    // clears the cache
    fun clearCache() {
        cache.evictAll()
        inFlight.clear()
    }

    suspend fun loadFullImage(url: String): ImageCacheEntry? {
        if (url.isBlank() || !url.startsWith("http", ignoreCase = true)) return null

        val fullUrl = "full_$url"
        val cached = cache.get(fullUrl)
        if (cached != null) return cached

        val deferred = mutex.withLock {
            inFlight[fullUrl] ?: scope.async {
                try {
                    val diskFile = getDiskCacheFile(fullUrl)
                    if (diskFile.exists() && diskFile.length() > 0) {
                        diskFile.setLastModified(System.currentTimeMillis())
                        val isAnimated = AnimatedImageDetector.isAnimatedFile(diskFile)
                        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(diskFile.absolutePath, options)
                        options.inSampleSize = calculateInSampleSize(options, 2000, 2000)
                        options.inJustDecodeBounds = false
                        val bmp = BitmapFactory.decodeFile(diskFile.absolutePath, options)
                        if (bmp != null) {
                            val entry = ImageCacheEntry(bitmap = bmp, animatedFile = if (isAnimated) diskFile else null)
                            cache.put(fullUrl, entry)
                            return@async entry
                        } else {
                            diskFile.delete()
                        }
                    }

                    val tempFile = java.io.File(diskFile.absolutePath + ".tmp")
                    val success = com.sharkord.android.data.network.ParallelDownloader.downloadFile(SharkordClient.okHttpClient, url, tempFile)
                    
                    if (success) {
                        val isAnimated = AnimatedImageDetector.isAnimatedFile(tempFile)
                        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(tempFile.absolutePath, options)
                        options.inSampleSize = calculateInSampleSize(options, 2000, 2000)
                        options.inJustDecodeBounds = false
                        val sourceBmp = BitmapFactory.decodeFile(tempFile.absolutePath, options)
                        
                        if (sourceBmp != null) {
                            try {
                                if (isAnimated) {
                                    tempFile.copyTo(diskFile, overwrite = true)
                                } else {
                                    java.io.FileOutputStream(diskFile).use { out ->
                                        @Suppress("DEPRECATION")
                                        sourceBmp.compress(Bitmap.CompressFormat.WEBP, 85, out)
                                    }
                                }
                            } catch (e: Exception) {}
                            tempFile.delete()
                            
                            val entry = ImageCacheEntry(bitmap = sourceBmp, animatedFile = if (isAnimated) diskFile else null)
                            cache.put(fullUrl, entry)
                            entry
                        } else {
                            tempFile.delete()
                            null
                        }
                    } else {
                        tempFile.delete()
                        null
                    }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    null
                } finally {
                    mutex.withLock {
                        inFlight.remove(fullUrl)
                    }
                }
            }.also { inFlight[fullUrl] = it }
        }

        return try {
            val result = deferred.await()
            result ?: cache.get(fullUrl)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            cache.get(fullUrl)
        }
    }

    private fun processAndSaveImage(
        diskFile: java.io.File,
        originalFile: java.io.File?,
        originalBitmap: Bitmap?,
        targetSizePx: Int = 400,
        maxKbSize: Int = 100
    ): Bitmap? {
        val sizeBytes = originalFile?.length() ?: 0L
        val needsCompression = originalFile == null || sizeBytes > maxKbSize * 1024

        var sourceBmp = originalBitmap
        var didDecode = false

        if (originalFile != null && sourceBmp == null) {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(originalFile.absolutePath, options)
            
            val width = options.outWidth
            val height = options.outHeight
            val maxDim = maxOf(width, height)
            
            val needsResizing = maxDim > targetSizePx * 1.5f

            if (!needsCompression && !needsResizing) {
                try {
                    if (originalFile.absolutePath != diskFile.absolutePath) {
                        originalFile.copyTo(diskFile, overwrite = true)
                    }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    Log.e(TAG, "Failed to save raw image to disk: ${e.message}")
                }
                options.inSampleSize = calculateInSampleSize(options, targetSizePx, targetSizePx)
                options.inJustDecodeBounds = false
                return BitmapFactory.decodeFile(originalFile.absolutePath, options)
            }

            options.inSampleSize = calculateInSampleSize(options, targetSizePx, targetSizePx)
            options.inJustDecodeBounds = false
            sourceBmp = BitmapFactory.decodeFile(originalFile.absolutePath, options)
            didDecode = true
        }

        if (sourceBmp == null) return null

        val size = minOf(sourceBmp.width, sourceBmp.height)
        val xOffset = (sourceBmp.width - size) / 2
        val yOffset = (sourceBmp.height - size) / 2
        
        var squaredBmp = sourceBmp
        if (sourceBmp.width != sourceBmp.height) {
            squaredBmp = Bitmap.createBitmap(sourceBmp, xOffset, yOffset, size, size)
            if (sourceBmp != squaredBmp && (didDecode || originalBitmap != null)) {
                sourceBmp.recycle()
            }
        }

        var finalBmp = squaredBmp
        if (squaredBmp.width > targetSizePx) {
            finalBmp = squaredBmp.scale(targetSizePx, targetSizePx, filter = true)
            if (squaredBmp != finalBmp) {
                squaredBmp.recycle()
            }
        }

        if (originalFile == null || needsCompression || squaredBmp != sourceBmp || finalBmp != squaredBmp) {
            try {
                java.io.FileOutputStream(diskFile).use { out ->
                    @Suppress("DEPRECATION")
                    finalBmp.compress(Bitmap.CompressFormat.WEBP, 65, out)
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.e(TAG, "Failed to compress image to disk: ${e.message}")
            }
        }

        return finalBmp
    }
}

// three-state result for async image loading
sealed class AsyncImageState {
    object Loading : AsyncImageState()
    data class Success(val painter: Painter) : AsyncImageState()
    object Failure : AsyncImageState()
    object Empty : AsyncImageState() // url was null/blank
}

@Composable
private fun rememberPainterForEntry(
    entry: ImageCacheEntry,
    maxAnimatedDimPx: Int = 512
): Painter {
    val staticPainter = remember(entry) { BitmapPainter(entry.bitmap.asImageBitmap()) }
    val animatedFile = entry.animatedFile ?: return staticPainter

    var animatedDrawable by remember(animatedFile, maxAnimatedDimPx) { mutableStateOf<AnimatedImageDrawable?>(null) }

    LaunchedEffect(animatedFile, maxAnimatedDimPx) {
        animatedDrawable = withContext(Dispatchers.IO) {
            try {
                if (!animatedFile.exists()) return@withContext null
                val source = ImageDecoder.createSource(animatedFile)
                val drawable = ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                    val w = info.size.width
                    val h = info.size.height
                    val maxDim = maxOf(w, h)
                    if (maxDim > maxAnimatedDimPx && maxDim > 0) {
                        val scale = maxAnimatedDimPx.toFloat() / maxDim.toFloat()
                        decoder.setTargetSize(
                            (w * scale).roundToInt().coerceAtLeast(1),
                            (h * scale).roundToInt().coerceAtLeast(1)
                        )
                    }
                }
                drawable as? AnimatedImageDrawable
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.w("ImageUtils", "Failed to decode animated drawable: ${e.message}")
                null
            }
        }
    }

    val drawable = animatedDrawable ?: return staticPainter
    return remember(drawable) { AnimatedDrawablePainter(drawable) }
}

@Composable
fun rememberFullImageState(url: String?): AsyncImageState {
    if (url.isNullOrBlank()) return AsyncImageState.Empty

    val fullUrl = "full_$url"
    val cached = ImageCacheManager.getCachedImage(fullUrl)
    var loadedEntry by remember(url) { mutableStateOf(cached) }
    var failed by remember(url) { mutableStateOf(false) }

    LaunchedEffect(url) {
        if (loadedEntry == null) {
            val entry = ImageCacheManager.loadFullImage(url)
            if (entry != null) {
                loadedEntry = entry
            } else {
                failed = true
            }
        }
    }

    val entry = loadedEntry
    return when {
        entry != null -> AsyncImageState.Success(rememberPainterForEntry(entry, maxAnimatedDimPx = 1024))
        failed -> AsyncImageState.Failure
        else -> AsyncImageState.Loading
    }
}

// loads an image from a URL and returns a tri-state [AsyncImageState]
// - [AsyncImageState.Empty]   — url was null / blank
// - [AsyncImageState.Loading] — fetch in-flight
// - [AsyncImageState.Success] — bitmap or animated drawable ready
// - [AsyncImageState.Failure] — network / decode error
@Composable
fun rememberAsyncImageState(url: String?): AsyncImageState {
    if (url.isNullOrBlank()) return AsyncImageState.Empty

    val cached = ImageCacheManager.getCachedImage(url)
    var loadedEntry by remember(url) { mutableStateOf(cached) }
    var failed by remember(url) { mutableStateOf(cached == null && ImageCacheManager.isKnownFailure(url)) }

    LaunchedEffect(url) {
        if (loadedEntry == null && !failed) {
            val entry = ImageCacheManager.loadImage(url)
            if (entry != null) {
                loadedEntry = entry
            } else {
                failed = true
            }
        }
    }

    val entry = loadedEntry
    return when {
        entry != null -> AsyncImageState.Success(rememberPainterForEntry(entry, maxAnimatedDimPx = 512))
        failed -> AsyncImageState.Failure
        else -> AsyncImageState.Loading
    }
}

// loads a video thumbnail from a URL and returns a tri-state [AsyncImageState]
@Composable
fun rememberVideoThumbnailState(url: String?): AsyncImageState {
    if (url.isNullOrBlank()) return AsyncImageState.Empty

    val cached = ImageCacheManager.getCachedImage(url)
    var state by remember(url) { 
        mutableStateOf<AsyncImageState>(
            if (cached != null) AsyncImageState.Success(BitmapPainter(cached.bitmap.asImageBitmap()))
            else AsyncImageState.Loading
        ) 
    }

    LaunchedEffect(url) {
        if (cached == null) {
            val bmp = ImageCacheManager.loadVideoThumbnail(url)
            state = if (bmp != null) {
                AsyncImageState.Success(BitmapPainter(bmp.asImageBitmap()))
            } else {
                AsyncImageState.Failure
            }
        }
    }

    return state
}

// loads an image from a URL asynchronously and returns a [Painter]
// - Returns **null** while loading OR when [url] is null/blank
// callers should render their own placeholder (spinner, initials, etc.)
// - Returns the [fallbackResourceId] painter only on a real load **failure**
// pass `null` for [fallbackResourceId] to get `null` on failure too
@Composable
fun rememberAsyncImagePainter(
    url: String?,
    fallbackResourceId: Int? = null
): Painter? {
    val imageState = rememberAsyncImageState(url)
    return when (imageState) {
        is AsyncImageState.Success -> imageState.painter
        is AsyncImageState.Failure -> fallbackResourceId?.takeIf { it > 0 }?.let { painterResource(id = it) }
        is AsyncImageState.Loading -> null   // caller shows spinner
        is AsyncImageState.Empty   -> null   // caller shows initials / icon
    }
}

// extended image state that also extracts edge colors from the bitmap
// for dynamic gradient backgrounds (used in server banner)
data class ExtendedImageState(
    val painter: Painter?,
    val leftColor: Color,
    val rightColor: Color
)

// loads an image and extracts left/right edge pixel colors for gradient effects
@Composable
fun rememberExtendedImageState(url: String?): ExtendedImageState {
    if (url.isNullOrBlank()) {
        return ExtendedImageState(null, Color.Transparent, Color.Transparent)
    }

    val cached = ImageCacheManager.getCachedImage(url)

    var painter by remember(url) { 
        mutableStateOf<Painter?>(if (cached != null) BitmapPainter(cached.bitmap.asImageBitmap()) else null) 
    }
    var leftColor by remember(url) { 
        mutableStateOf(if (cached != null) Color(cached.bitmap[0, cached.bitmap.height / 2]) else Color.Transparent)
    }
    var rightColor by remember(url) { 
        mutableStateOf(if (cached != null) Color(cached.bitmap[cached.bitmap.width - 1, cached.bitmap.height / 2]) else Color.Transparent)
    }

    LaunchedEffect(url) {
        if (cached == null) {
            val entry = ImageCacheManager.loadImage(url)
            if (entry != null) {
                val bmp = entry.bitmap
                // extract edge colors on background thread
                withContext(Dispatchers.Default) {
                    val leftCol = bmp[0, bmp.height / 2]
                    val rightCol = bmp[bmp.width - 1, bmp.height / 2]
                    
                    leftColor = Color(leftCol)
                    rightColor = Color(rightCol)
                    painter = BitmapPainter(bmp.asImageBitmap())
                }
            }
        }
    }

    return ExtendedImageState(painter, leftColor, rightColor)
}
