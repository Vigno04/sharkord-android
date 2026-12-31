package com.sharkord.android.ui.home.components

import com.sharkord.android.data.model.MessageMetadata
import com.sharkord.android.utils.HtmlNode
import java.net.URI

internal val MessageMetadata.previewImageUrl: String?
    get() = images?.firstOrNull { it.isNotBlank() }?.trim() ?: url.takeIf { mediaType == "image" }

internal val MessageMetadata.previewFaviconUrl: String?
    get() = favicons?.firstOrNull { it.isNotBlank() }?.trim()

internal val MessageMetadata.domainName: String?
    get() = try {
        val host = URI(url).host?.lowercase()?.removePrefix("www.")?.removePrefix("m.")
        host?.takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }

internal fun MessageMetadata.shouldShowPreview(): Boolean = when (kind) {
    "media" -> mediaType == "image"
    "open_graph", "fallback", null ->
        !description.isNullOrBlank() ||
            title.orEmpty().trim().length > 1 ||
            siteName.orEmpty().trim().length > 1 ||
            previewImageUrl != null
    else -> false
}

/**
 * Matches the Sharkord web client's `getYoutubeVideoId` helper for `youtu.be`,
 * `/watch?v=`, `/shorts/`, `/embed/`, `/v/`, and `/live/` URLs.
 */
internal fun extractYoutubeVideoId(href: String?): String? {
    if (href.isNullOrBlank()) return null
    val cleaned = href.trim().replace("&amp;", "&")
    val uri = try { URI(cleaned) } catch (_: Exception) { return null }
    val host = uri.host?.lowercase()?.removePrefix("www.")?.removePrefix("m.")?.removePrefix("music.") ?: return null
    val pathSegments = uri.path?.split("/")?.filter { it.isNotBlank() }.orEmpty()

    if (host == "youtu.be") {
        return pathSegments.firstOrNull()?.takeIf { it.isNotBlank() }
    }
    if (!host.endsWith("youtube.com") && !host.endsWith("youtube-nocookie.com")) return null

    if (pathSegments.firstOrNull() == "watch") {
        val query = uri.rawQuery ?: return null
        return query.split("&")
            .mapNotNull { pair ->
                val eq = pair.indexOf('=')
                if (eq <= 0) null else pair.substring(0, eq) to pair.substring(eq + 1)
            }
            .firstOrNull { (k, _) -> k == "v" }
            ?.second
            ?.takeIf { it.isNotBlank() }
    }

    val first = pathSegments.firstOrNull()
    if (first != null && first in setOf("shorts", "embed", "v", "live")) {
        return pathSegments.getOrNull(1)?.takeIf { it.isNotBlank() }
    }
    return null
}

/**
 * Collects unique `http(s)` `<a href="...">` URLs from a parsed message AST.
 */
internal fun collectMessageLinkUrls(nodes: List<HtmlNode>): List<String> {
    val urls = LinkedHashSet<String>()
    val bareUrlRegex = Regex("""(?i)(?<![\p{L}\p{N}])https?://[^\s<>|\]\["']+""")
    fun walk(list: List<HtmlNode>, insideAnchor: Boolean) {
        for (node in list) {
            when (node) {
                is HtmlNode.Element -> {
                    val isAnchor = node.tag == "a"
                    if (isAnchor) {
                        val href = node.attrs["href"]?.trim()
                        if (!href.isNullOrBlank() && (href.startsWith("http://", true) || href.startsWith("https://", true))) {
                            urls.add(href)
                        }
                    }
                    if (node.tag != "pre" && node.tag != "code") {
                        walk(node.children, insideAnchor || isAnchor)
                    }
                }
                is HtmlNode.Text -> {
                    if (!insideAnchor && node.value.contains("http", ignoreCase = true)) {
                        for (match in bareUrlRegex.findAll(node.value)) {
                            val trimmed = com.sharkord.android.utils.MessageHtmlUtils.trimTrailingUrlPunctuation(match.value)
                            if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
                                urls.add(trimmed)
                            }
                        }
                    }
                }
            }
        }
    }
    walk(nodes, insideAnchor = false)
    return urls.toList()
}

internal fun normalizeComparableUrl(href: String): String {
    val decoded = href.replace("&amp;", "&")
    return try {
        val uri = URI(decoded)
        URI(uri.scheme, uri.authority, uri.path, uri.query, null).toString()
    } catch (_: Exception) {
        decoded.substringBefore('#')
    }
}

/**
 * Unwraps Google Search redirect wrapper URLs (`https://www.google.com/url?...&url=...` or `q=...`)
 * so link previews fetch the actual destination page instead of Google's "Redirect Notice".
 */
internal fun unwrapRedirectUrl(href: String): String {
    val decoded = href.replace("&amp;", "&")
    val uri = try { URI(decoded) } catch (_: Exception) { return decoded }
    val host = uri.host?.lowercase()?.removePrefix("www.") ?: return decoded
    if (!host.startsWith("google.") || uri.path != "/url") return decoded
    val query = uri.rawQuery ?: return decoded
    val target = query.split("&")
        .mapNotNull { pair ->
            val eq = pair.indexOf('=')
            if (eq <= 0) null else pair.substring(0, eq) to pair.substring(eq + 1)
        }
        .firstOrNull { (k, _) -> k == "url" || k == "q" }
        ?.second
        ?.let { try { java.net.URLDecoder.decode(it, "UTF-8") } catch (_: Exception) { null } }
    return if (!target.isNullOrBlank() && (target.startsWith("http://", true) || target.startsWith("https://", true))) {
        target
    } else {
        decoded
    }
}

/**
 * Resolves preview image and favicon URLs:
 * - Absolute `http(s)://` URLs are returned as-is.
 * - Sharkord server proxy/public paths (`/media-proxy?...`, `/public/...`) ALWAYS resolve
 *   against [serverFallbackBase] (matching the web client's `resolveServerUrl`).
 * - When [preferServerBaseForRootRelative] is true (server-provided `MessageMetadata`), any
 *   other root-relative `/path` also resolves against [serverFallbackBase].
 * - Protocol-relative (`//cdn.example/...`) and page-relative URLs resolve against [pageUrl].
 */
internal fun resolvePreviewAssetUrl(
    rawUrl: String?,
    pageUrl: String?,
    serverFallbackBase: String? = null,
    preferServerBaseForRootRelative: Boolean = false
): String? {
    val trimmed = rawUrl?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    if (trimmed.contains("data:image/svg", ignoreCase = true) ||
        trimmed.contains("data%3Aimage%2Fsvg", ignoreCase = true)
    ) {
        return null
    }
    if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
        return trimmed
    }

    val cleanServerBase = serverFallbackBase?.trimEnd('/')
    if (!cleanServerBase.isNullOrBlank()) {
        if (trimmed.startsWith("/media-proxy", ignoreCase = true) ||
            trimmed.startsWith("/public/", ignoreCase = true) ||
            (preferServerBaseForRootRelative && trimmed.startsWith("/") && !trimmed.startsWith("//"))
        ) {
            return "$cleanServerBase$trimmed"
        }
    }

    val pageUri = pageUrl?.let {
        try { URI(it) } catch (_: Exception) { null }
    }
    if (pageUri != null && (pageUri.scheme.equals("http", true) || pageUri.scheme.equals("https", true)) && !pageUri.host.isNullOrBlank()) {
        if (trimmed.startsWith("//")) {
            return "${pageUri.scheme}:$trimmed"
        }
        return try {
            pageUri.resolve(trimmed).toString()
        } catch (_: Exception) {
            null
        }
    }

    if (!cleanServerBase.isNullOrBlank()) {
        if (trimmed.startsWith("/")) return "$cleanServerBase$trimmed"
        val encoded = try {
            java.net.URLEncoder.encode(trimmed, "UTF-8").replace("+", "%20")
        } catch (_: Exception) {
            trimmed
        }
        return "$cleanServerBase/public/$encoded"
    }
    return null
}

private fun isGenericTitle(title: String?, siteName: String?, domain: String?): Boolean {
    val t = title?.trim()?.trimStart('-', '–', '—', ' ')?.lowercase().orEmpty()
    if (t.length <= 2) return true
    if (!siteName.isNullOrBlank() && t == siteName.trim().lowercase()) return true
    if (t == "youtube" ||
        t.startsWith("robot check") ||
        t.startsWith("attention required") ||
        t.startsWith("just a moment") ||
        t.startsWith("sorry! something went wrong") ||
        t == "redirect notice" ||
        t == "avviso di reindirizzamento"
    ) {
        return true
    }
    if (!domain.isNullOrBlank()) {
        val bareDomain = domain.substringBefore('.')
        if (t == domain || t == bareDomain || t == "$domain.") {
            return true
        }
    }
    return false
}

private fun isGenericDescription(description: String?): Boolean {
    val d = description?.trim()?.lowercase().orEmpty()
    if (d.isEmpty()) return true
    return d.startsWith("enjoy the videos and music you love") ||
        d.startsWith("divertiti con i video e la musica che ami") ||
        d.startsWith("share your videos with friends, family, and the world") ||
        d.startsWith("condividi i tuoi video con gli amici") ||
        d.startsWith("enter the characters you see below")
}

private fun isPlaceholderPreviewImage(imageUrl: String?): Boolean {
    if (imageUrl.isNullOrBlank()) return true
    val lower = imageUrl.lowercase()
    return lower.contains("yt_1200") ||
        lower.contains("youtube_social_icon") ||
        lower.contains("fls-eu.amazon") ||
        lower.contains("fls-na.amazon") ||
        lower.contains("fls-fe.amazon") ||
        lower.contains("uedata") ||
        lower.contains("/batch/1/op/")
}

/**
 * Returns true when server-provided link metadata is missing an image, title, or meaningful
 * description and could benefit from client-side OpenGraph / oEmbed / JSON-LD enrichment.
 */
internal fun MessageMetadata.needsEnrichment(): Boolean {
    if (kind == "media") return false
    if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return false
    if (unwrapRedirectUrl(url) != url.replace("&amp;", "&")) return true
    val hasImage = !isPlaceholderPreviewImage(previewImageUrl)
    val hasGoodTitle = !isGenericTitle(title, siteName, domainName)
    val hasDescription = !isGenericDescription(description)
    return !hasImage || !hasGoodTitle || !hasDescription
}

/**
 * Merges [enriched] metadata into this server [MessageMetadata], filling missing or
 * generic fields so high-quality server data is preserved while incomplete previews
 * (or redirect-wrapper pages like Google's Redirect Notice) gain real titles, images,
 * and descriptions.
 */
internal fun MessageMetadata.mergeEnrichment(enriched: MessageMetadata): MessageMetadata {
    val unwrappedUrl = unwrapRedirectUrl(url)
    val isRedirectWrapper = unwrappedUrl != url.replace("&amp;", "&")
    if (isRedirectWrapper) {
        return copy(
            kind = "open_graph",
            url = unwrappedUrl,
            title = enriched.title?.takeIf { it.isNotBlank() } ?: title,
            description = enriched.description?.takeIf { it.isNotBlank() } ?: description,
            siteName = enriched.siteName?.takeIf { it.isNotBlank() } ?: enriched.domainName ?: siteName,
            images = enriched.images?.takeIf { it.isNotEmpty() } ?: images,
            favicons = enriched.favicons?.takeIf { it.isNotEmpty() } ?: favicons
        )
    }

    val domain = domainName
    val finalTitle = if (isGenericTitle(title, siteName, domain) && !enriched.title.isNullOrBlank() && !isGenericTitle(enriched.title, enriched.siteName, domain)) {
        enriched.title
    } else {
        title?.takeIf { it.isNotBlank() } ?: enriched.title
    }
    val finalDesc = if (isGenericDescription(description)) {
        enriched.description?.takeIf { !isGenericDescription(it) } ?: description?.takeIf { it.isNotBlank() } ?: enriched.description
    } else {
        description
    }
    val finalSite = siteName?.takeIf { it.isNotBlank() } ?: enriched.siteName
    val finalImages = if (!isPlaceholderPreviewImage(previewImageUrl)) images else enriched.images?.takeIf { it.isNotEmpty() } ?: images
    val finalFavicons = if (previewFaviconUrl != null) favicons else enriched.favicons?.takeIf { it.isNotEmpty() }
    return copy(
        kind = if ((kind == null || kind == "fallback") && (!finalTitle.isNullOrBlank() || !finalImages.isNullOrEmpty())) "open_graph" else kind,
        title = finalTitle,
        description = finalDesc,
        siteName = finalSite,
        images = finalImages,
        favicons = finalFavicons
    )
}
