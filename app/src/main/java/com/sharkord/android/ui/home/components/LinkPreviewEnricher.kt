package com.sharkord.android.ui.home.components

import android.util.Log
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.sharkord.android.data.model.MessageMetadata
import com.sharkord.android.utils.MessageHtmlParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * General, standards-based client-side link preview enricher for URLs where the Sharkord
 * server returned missing or incomplete metadata (e.g. YouTube, Amazon, or sites with JS/consent
 * gates). Uses official oEmbed (including YouTube's public oEmbed endpoint), OpenGraph / Twitter
 * Card meta tags, `<meta name="title">`, `<title>`, and JSON-LD structured data (`Product`,
 * `VideoObject`, `Article`, etc.) without leaking Sharkord server cookies.
 */
object LinkPreviewEnricher {
    private const val TAG = "LinkPreviewEnricher"
    private const val MAX_HTML_BYTES = 512 * 1024
    private const val NEGATIVE_CACHE_TTL_MS = 5 * 60 * 1000L
    private const val POSITIVE_CACHE_TTL_MS = 60 * 60 * 1000L

    // Preview crawler UA used first: sites like Amazon and YouTube serve rich OpenGraph
    // tags (product image, title, description; video title, description, thumbnail) to
    // WhatsApp's preview crawler while omitting them or showing consent walls to browsers.
    private const val WHATSAPP_PREVIEW_UA = "WhatsApp/2.23.20.0"
    private const val BROWSER_FALLBACK_UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private data class FetchedText(
        val body: String,
        val finalUrl: String
    )

    private data class CacheEntry(
        val metadata: MessageMetadata?,
        val fetchedAtMs: Long
    )

    private val cache = ConcurrentHashMap<String, CacheEntry>()

    // Isolated client with NO Sharkord CookieJar so server/SSO cookies are never sent to third-party links.
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    /**
     * Synchronously returns [meta] merged with any valid cached enrichment so scrolling a
     * preview card back into view never flashes or jumps while waiting for an effect.
     */
    fun peekCached(meta: MessageMetadata): MessageMetadata {
        val url = unwrapRedirectUrl(meta.url.trim())
        val cached = cache[url] ?: return meta
        val ttl = if (cached.metadata != null) POSITIVE_CACHE_TTL_MS else NEGATIVE_CACHE_TTL_MS
        if (System.currentTimeMillis() - cached.fetchedAtMs >= ttl) return meta
        return cached.metadata?.let { meta.mergeEnrichment(it) } ?: meta
    }

    suspend fun enrichIfNeeded(meta: MessageMetadata): MessageMetadata {
        if (!meta.needsEnrichment()) return meta
        val url = unwrapRedirectUrl(meta.url.trim())
        val now = System.currentTimeMillis()
        val cached = cache[url]
        if (cached != null) {
            val ttl = if (cached.metadata != null) POSITIVE_CACHE_TTL_MS else NEGATIVE_CACHE_TTL_MS
            if (now - cached.fetchedAtMs < ttl) {
                return cached.metadata?.let { meta.mergeEnrichment(it) } ?: meta
            }
        }

        val enriched = withContext(Dispatchers.IO) {
            try {
                fetchEnrichment(url).also { res ->
                    Log.d(TAG, "Enriched $url -> title=${res?.title?.take(40)}, img=${res?.previewImageUrl != null}, desc=${!res?.description.isNullOrBlank()}")
                }
            } catch (e: Exception) {
                Log.d(TAG, "Enrichment failed for $url: ${e.message}")
                null
            }
        }
        cache[url] = CacheEntry(enriched, now)
        return enriched?.let { meta.mergeEnrichment(it) } ?: meta
    }

    private fun fetchEnrichment(pageUrl: String): MessageMetadata? {
        val htmlAccept = "text/html,application/xhtml+xml;q=0.9,*/*;q=0.5"
        var result: MessageMetadata? = null
        var discoveredOEmbedUrl: String? = null
        var effectiveUrl = pageUrl

        // 1. Primary fetch with WhatsApp preview UA (Amazon, YouTube, Spotify, Reddit, etc.
        // return clean OpenGraph title, image, and description to this UA).
        val primary = fetchLimitedText(pageUrl, htmlAccept, WHATSAPP_PREVIEW_UA)
        if (primary != null) {
            effectiveUrl = primary.finalUrl
            val parsed = extractFromHtmlInternal(primary.body, effectiveUrl)
            result = parsed.metadata
            discoveredOEmbedUrl = parsed.oEmbedUrl
        }

        // 2. Fallback to standard mobile browser UA if the primary fetch failed or returned
        // incomplete metadata (e.g. a site that blocks crawler UAs).
        if (result == null || result.needsEnrichment()) {
            val fallback = fetchLimitedText(pageUrl, htmlAccept, BROWSER_FALLBACK_UA)
            if (fallback != null) {
                effectiveUrl = fallback.finalUrl
                val parsed = extractFromHtmlInternal(fallback.body, effectiveUrl)
                if (parsed.metadata != null) {
                    result = result?.mergeEnrichment(parsed.metadata) ?: parsed.metadata
                }
                if (discoveredOEmbedUrl.isNullOrBlank()) {
                    discoveredOEmbedUrl = parsed.oEmbedUrl
                }
            }
        }

        // 3. oEmbed fallback (YouTube official oEmbed or page-discovered oEmbed) when
        // title, image, or description is still missing.
        val oEmbedCandidate = discoveredOEmbedUrl ?: discoverYouTubeOEmbedUrl(effectiveUrl) ?: discoverYouTubeOEmbedUrl(pageUrl)
        if ((result == null || result.needsEnrichment()) && !oEmbedCandidate.isNullOrBlank()) {
            val oEmbedFetched = fetchLimitedText(oEmbedCandidate, "application/json", BROWSER_FALLBACK_UA)
            if (oEmbedFetched != null) {
                val oEmbedMeta = parseOEmbedJson(oEmbedFetched.body, effectiveUrl)
                if (oEmbedMeta != null) {
                    result = result?.mergeEnrichment(oEmbedMeta) ?: oEmbedMeta
                }
            }
        }

        return result
    }

    private fun fetchLimitedText(
        url: String,
        acceptHeader: String,
        userAgent: String = WHATSAPP_PREVIEW_UA
    ): FetchedText? {
        val request = Request.Builder()
            .url(url)
            .header("Accept", acceptHeader)
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("User-Agent", userAgent)
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val contentType = response.header("Content-Type").orEmpty().lowercase()
            val expectsJson = acceptHeader.contains("json", ignoreCase = true) && !acceptHeader.contains("html", ignoreCase = true)
            if (expectsJson) {
                if (!contentType.contains("json") && !contentType.contains("text/plain")) return null
            } else {
                if (contentType.isNotEmpty() && !contentType.contains("html") && !contentType.contains("xml")) return null
            }
            val body = response.body
            val source = body.source()
            val bytes = ByteArray(MAX_HTML_BYTES)
            var total = 0
            while (total < MAX_HTML_BYTES) {
                val read = source.read(bytes, total, MAX_HTML_BYTES - total)
                if (read == -1) break
                total += read
            }
            if (total <= 0) return null
            val finalUrl = response.request.url.toString()
            return FetchedText(String(bytes, 0, total, Charsets.UTF_8), finalUrl)
        }
    }

    private data class HtmlExtractionResult(
        val metadata: MessageMetadata?,
        val oEmbedUrl: String?
    )

    private val metaTagRegex = Regex("""<meta\b([^>]*)/?>""", RegexOption.IGNORE_CASE)
    private val linkTagRegex = Regex("""<link\b([^>]*)/?>""", RegexOption.IGNORE_CASE)
    private val titleTagRegex = Regex("""<title\b[^>]*>([\s\S]*?)</title>""", RegexOption.IGNORE_CASE)
    private val jsonLdRegex = Regex("""<script\b[^>]*type=["']application/ld\+json["'][^>]*>([\s\S]*?)</script>""", RegexOption.IGNORE_CASE)
    private val attrRegex = Regex("""([a-zA-Z0-9_:-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))""")

    private fun parseTagAttrs(raw: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        for (m in attrRegex.findAll(raw)) {
            val key = m.groupValues[1].lowercase()
            val value = m.groupValues[2].ifEmpty { m.groupValues[3].ifEmpty { m.groupValues[4] } }
            map[key] = MessageHtmlParser.decodeEntities(value).trim()
        }
        return map
    }

    internal fun extractFromHtml(html: String, pageUrl: String): MessageMetadata? =
        extractFromHtmlInternal(html, pageUrl).metadata

    private fun extractFromHtmlInternal(html: String, pageUrl: String): HtmlExtractionResult {
        val metaValues = LinkedHashMap<String, String>()
        for (match in metaTagRegex.findAll(html)) {
            val attrs = parseTagAttrs(match.groupValues[1])
            val key = (attrs["property"] ?: attrs["name"] ?: attrs["itemprop"])?.lowercase() ?: continue
            val content = attrs["content"]?.takeIf { it.isNotBlank() } ?: continue
            if (!metaValues.containsKey(key)) {
                metaValues[key] = content
            }
        }

        var oEmbedUrl: String? = null
        val favicons = mutableListOf<String>()
        for (match in linkTagRegex.findAll(html)) {
            val attrs = parseTagAttrs(match.groupValues[1])
            val rel = attrs["rel"]?.lowercase().orEmpty()
            val type = attrs["type"]?.lowercase().orEmpty()
            val href = attrs["href"]?.takeIf { it.isNotBlank() } ?: continue

            if (oEmbedUrl == null && rel.contains("alternate") && type.contains("json+oembed")) {
                oEmbedUrl = resolvePreviewAssetUrl(href, pageUrl)
            }
            if (rel.contains("icon")) {
                resolvePreviewAssetUrl(href, pageUrl)?.let { if (it !in favicons) favicons.add(it) }
            }
        }

        fun normalizeText(raw: String?): String? =
            raw?.replace(Regex("""\s+"""), " ")?.trim()?.takeIf { it.isNotEmpty() }

        var title = normalizeText(metaValues["og:title"] ?: metaValues["twitter:title"] ?: metaValues["title"])
        var description = normalizeText(metaValues["og:description"] ?: metaValues["twitter:description"] ?: metaValues["description"])
        var siteName = normalizeText(metaValues["og:site_name"])
        val images = mutableListOf<String>()

        val domain = try {
            URI(pageUrl).host?.lowercase()?.removePrefix("www.")?.removePrefix("m.")
        } catch (_: Exception) {
            null
        }
        fun titleIsWeak(candidate: String?): Boolean {
            val t = candidate?.trim()?.lowercase().orEmpty()
            if (t.length <= 2) return true
            val currentSite = siteName?.trim()?.lowercase()
            if (!currentSite.isNullOrBlank() && t == currentSite) return true
            if (t.startsWith("robot check") || t.startsWith("attention required") || t.startsWith("just a moment") || t.startsWith("sorry! something went wrong")) {
                return true
            }
            if (!domain.isNullOrBlank() && (t == domain || t == domain.substringBefore('.'))) return true
            return false
        }

        listOf("og:image:secure_url", "og:image", "twitter:image", "twitter:image:src").forEach { key ->
            metaValues[key]?.let { raw ->
                resolvePreviewAssetUrl(raw, pageUrl)?.let { resolved ->
                    if (resolved !in images) images.add(resolved)
                }
            }
        }

        // Standard JSON-LD structured data fallback (covers e-commerce products, videos, articles)
        for (match in jsonLdRegex.findAll(html)) {
            val json = match.groupValues[1].trim()
            val ld = extractFromJsonLd(json, pageUrl) ?: continue
            if (titleIsWeak(title) && !ld.title.isNullOrBlank()) title = ld.title
            if (description.isNullOrBlank() && !ld.description.isNullOrBlank()) description = ld.description
            if (images.isEmpty() && !ld.images.isNullOrEmpty()) images.addAll(ld.images)
            if (siteName.isNullOrBlank() && !ld.siteName.isNullOrBlank()) siteName = ld.siteName
            // Append price info if present on a product offer and not already shown in description
            val pricePrefix = ld.priceLabel
            if (!pricePrefix.isNullOrBlank() && description?.contains(pricePrefix) != true) {
                description = if (description.isNullOrBlank()) pricePrefix else "$pricePrefix · $description"
            }
        }

        if (titleIsWeak(title)) {
            val rawTitle = titleTagRegex.find(html)?.groupValues?.get(1)?.trim()
            if (!rawTitle.isNullOrBlank()) {
                val decoded = MessageHtmlParser.decodeEntities(rawTitle)
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                if (!titleIsWeak(decoded)) title = decoded
            }
        }

        val priceMeta = metaValues["product:price:amount"]
        val currencyMeta = metaValues["product:price:currency"]
        if (!priceMeta.isNullOrBlank()) {
            val label = formatPrice(priceMeta, currencyMeta)
            if (label != null && description?.contains(label) != true) {
                description = if (description.isNullOrBlank()) label else "$label · $description"
            }
        }

        val metadata = if (!title.isNullOrBlank() || !description.isNullOrBlank() || images.isNotEmpty()) {
            MessageMetadata(
                kind = "open_graph",
                url = pageUrl,
                title = title,
                description = description,
                siteName = siteName,
                images = images.takeIf { it.isNotEmpty() },
                favicons = favicons.takeIf { it.isNotEmpty() }
            )
        } else null

        return HtmlExtractionResult(metadata = metadata, oEmbedUrl = oEmbedUrl)
    }

    private data class JsonLdInfo(
        val title: String? = null,
        val description: String? = null,
        val siteName: String? = null,
        val images: List<String> = emptyList(),
        val priceLabel: String? = null
    )

    private fun extractFromJsonLd(rawJson: String, pageUrl: String): JsonLdInfo? {
        return try {
            val element = JsonParser.parseString(rawJson)
            val objects = mutableListOf<JsonObject>()
            collectJsonObjects(element, objects)

            val preferredTypes = setOf("product", "videoobject", "article", "newsarticle", "blogposting", "webpage")
            val target = objects.firstOrNull { obj ->
                val typeStr = obj.get("@type")?.let {
                    if (it.isJsonPrimitive) it.asString.lowercase()
                    else if (it.isJsonArray) it.asJsonArray.joinToString(",") { e -> e.asString.lowercase() }
                    else ""
                }.orEmpty()
                preferredTypes.any { typeStr.contains(it) }
            } ?: return null

            val title = target.stringOrNull("name") ?: target.stringOrNull("headline")
            val description = target.stringOrNull("description")
            val siteName = target.getAsJsonObjectOrNull("publisher")?.stringOrNull("name")
                ?: target.getAsJsonObjectOrNull("author")?.stringOrNull("name")
            val images = extractImageUrls(target.get("image"), pageUrl)
            val priceLabel = extractOfferPrice(target.get("offers"))

            JsonLdInfo(
                title = title,
                description = description,
                siteName = siteName,
                images = images,
                priceLabel = priceLabel
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun collectJsonObjects(element: JsonElement?, out: MutableList<JsonObject>) {
        if (element == null || element.isJsonNull) return
        when {
            element.isJsonObject -> {
                val obj = element.asJsonObject
                out.add(obj)
                obj.get("@graph")?.let { collectJsonObjects(it, out) }
            }
            element.isJsonArray -> {
                element.asJsonArray.forEach { collectJsonObjects(it, out) }
            }
        }
    }

    private fun extractImageUrls(element: JsonElement?, pageUrl: String): List<String> {
        if (element == null || element.isJsonNull) return emptyList()
        val rawUrls = mutableListOf<String>()
        when {
            element.isJsonPrimitive -> rawUrls.add(element.asString)
            element.isJsonObject -> element.asJsonObject.stringOrNull("url")?.let { rawUrls.add(it) }
            element.isJsonArray -> element.asJsonArray.forEach { item ->
                when {
                    item.isJsonPrimitive -> rawUrls.add(item.asString)
                    item.isJsonObject -> item.asJsonObject.stringOrNull("url")?.let { rawUrls.add(it) }
                }
            }
        }
        return rawUrls.mapNotNull { resolvePreviewAssetUrl(it, pageUrl) }.distinct()
    }

    private fun extractOfferPrice(offers: JsonElement?): String? {
        if (offers == null || offers.isJsonNull) return null
        val obj = when {
            offers.isJsonObject -> offers.asJsonObject
            offers.isJsonArray -> offers.asJsonArray.firstOrNull { it.isJsonObject }?.asJsonObject
            else -> null
        } ?: return null
        val price = obj.stringOrNull("price") ?: obj.stringOrNull("lowPrice") ?: return null
        val currency = obj.stringOrNull("priceCurrency")
        return formatPrice(price, currency)
    }

    private fun formatPrice(price: String, currency: String?): String? {
        val clean = price.trim()
        if (clean.isEmpty()) return null
        return when (currency?.uppercase()) {
            "EUR" -> "€$clean"
            "USD" -> "$$clean"
            "GBP" -> "£$clean"
            null, "" -> clean
            else -> "$clean ${currency.uppercase()}"
        }
    }

    internal fun parseOEmbedJson(rawJson: String, pageUrl: String): MessageMetadata? {
        return try {
            val obj = JsonParser.parseString(rawJson).asJsonObject
            val title = obj.stringOrNull("title")
            val author = obj.stringOrNull("author_name")
            val provider = obj.stringOrNull("provider_name")
            val thumb = obj.stringOrNull("thumbnail_url")?.let { resolvePreviewAssetUrl(it, pageUrl) }
            if (title.isNullOrBlank() && thumb.isNullOrBlank()) return null
            MessageMetadata(
                kind = "open_graph",
                url = pageUrl,
                title = title,
                description = author?.takeIf { it.isNotBlank() && it != provider },
                siteName = provider,
                images = thumb?.let { listOf(it) }
            )
        } catch (_: Exception) {
            null
        }
    }

    internal fun discoverYouTubeOEmbedUrl(pageUrl: String): String? {
        val uri = try { URI(pageUrl) } catch (_: Exception) { return null }
        val host = uri.host?.lowercase()?.removePrefix("www.")?.removePrefix("m.") ?: return null
        val isYouTube = host == "youtube.com" || host == "youtu.be" || host == "youtube-nocookie.com"
        if (!isYouTube) return null
        val encoded = URLEncoder.encode(pageUrl, "UTF-8")
        return "https://www.youtube.com/oembed?url=$encoded&format=json"
    }

    private fun JsonObject.stringOrNull(key: String): String? {
        val el = get(key) ?: return null
        return if (el.isJsonPrimitive) el.asString.trim().takeIf { it.isNotEmpty() } else null
    }

    private fun JsonObject.getAsJsonObjectOrNull(key: String): JsonObject? {
        val el = get(key) ?: return null
        return if (el.isJsonObject) el.asJsonObject else null
    }
}
