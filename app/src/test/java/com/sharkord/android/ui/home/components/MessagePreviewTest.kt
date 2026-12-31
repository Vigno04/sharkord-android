package com.sharkord.android.ui.home.components

import com.sharkord.android.data.model.MessageMetadata
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessagePreviewTest {
    private val card = MessageMetadata(kind = "open_graph", url = "https://example.org", title = "X")

    @Test
    fun missingOrNullKindUsesFallbackPreviewRules() {
        val gson = Gson()
        for (json in listOf(
            """{"url":"https://example.org"}""",
            """{"url":"https://example.org","kind":null}"""
        )) {
            val meta = gson.fromJson(json, MessageMetadata::class.java)
            assertFalse(meta.shouldShowPreview())
            assertTrue(meta.copy(title = "Example").shouldShowPreview())
            assertEquals("open_graph", meta.mergeEnrichment(card.copy(title = "Example")).kind)
        }
    }

    @Test
    fun hidesSingleCharacterTitle() {
        assertFalse(card.shouldShowPreview())
    }

    @Test
    fun hidesEmptyCardsAndTrimsBothLabels() {
        assertFalse(card.copy(title = null).shouldShowPreview())
        assertFalse(card.copy(title = " A ", siteName = " 字 ", description = " ", images = listOf("")).shouldShowPreview())
    }

    @Test
    fun imageAloneKeepsCardVisible() {
        assertTrue(card.copy(images = listOf(" ", "https://example.org/image.png")).shouldShowPreview())
    }

    @Test
    fun descriptionAloneKeepsCardVisible() {
        assertTrue(card.copy(description = "a").shouldShowPreview())
    }

    @Test
    fun twoCharacterTitleAloneKeepsCardVisible() {
        assertTrue(card.copy(title = "AB").shouldShowPreview())
    }

    @Test
    fun twoCharacterSiteNameAloneKeepsCardVisible() {
        assertTrue(card.copy(siteName = "AB").shouldShowPreview())
    }

    @Test
    fun fallbackCardsFollowTheSameRule() {
        val fallback = card.copy(kind = "fallback")
        assertFalse(fallback.shouldShowPreview())
        assertTrue(fallback.copy(siteName = "AB").shouldShowPreview())
    }

    @Test
    fun directImagesRemainVisibleWithoutThumbnails() {
        assertTrue(card.copy(mediaType = "image").shouldShowPreview())
        assertTrue(card.copy(kind = "media", mediaType = "image").shouldShowPreview())
        assertFalse(card.copy(kind = "media", mediaType = "video", title = "Video").shouldShowPreview())
    }

    @Test
    fun resolvesRelativeAndProtocolRelativeAssetUrls() {
        assertEquals(
            "https://m.media-amazon.com/images/I/abc.jpg",
            resolvePreviewAssetUrl("//m.media-amazon.com/images/I/abc.jpg", "https://www.amazon.com/dp/B001")
        )
        assertEquals(
            "https://example.org/og/card.png",
            resolvePreviewAssetUrl("/og/card.png", "https://example.org/post/123")
        )
        assertEquals(
            "https://srv.test/public/photo.png",
            resolvePreviewAssetUrl("photo.png", "not-a-url", "https://srv.test")
        )
        // Sharkord server /media-proxy paths MUST always resolve against the Sharkord server, not pageUrl
        assertEquals(
            "https://sharkord.example/media-proxy?url=https%3A%2F%2Fi.ytimg.com%2Fvi%2Fabc%2Fhqdefault.jpg&signature=sig",
            resolvePreviewAssetUrl(
                "/media-proxy?url=https%3A%2F%2Fi.ytimg.com%2Fvi%2Fabc%2Fhqdefault.jpg&signature=sig",
                "https://www.youtube.com/watch?v=abc",
                "https://sharkord.example",
                preferServerBaseForRootRelative = true
            )
        )
        assertEquals(
            "https://sharkord.example/assets/card.png",
            resolvePreviewAssetUrl(
                "/assets/card.png",
                "https://example.org/post",
                "https://sharkord.example",
                preferServerBaseForRootRelative = true
            )
        )
        assertNull(resolvePreviewAssetUrl("  ", "https://example.org"))
    }

    @Test
    fun extractsYoutubeVideoIdsFromStandardUrls() {
        assertEquals("abc123", extractYoutubeVideoId("https://www.youtube.com/watch?v=abc123&t=10"))
        assertEquals("abc123", extractYoutubeVideoId("https://www.youtube.com/watch?si=xyz&amp;v=abc123"))
        assertEquals("abc123", extractYoutubeVideoId("https://music.youtube.com/watch?v=abc123"))
        assertEquals("abc123", extractYoutubeVideoId("https://youtu.be/abc123"))
        assertEquals("abc123", extractYoutubeVideoId("https://youtube.com/shorts/abc123"))
        assertEquals("abc123", extractYoutubeVideoId("https://www.youtube.com/live/abc123"))
        assertEquals("abc123", extractYoutubeVideoId("https://www.youtube.com/embed/abc123"))
        assertEquals("abc123", extractYoutubeVideoId("https://www.youtube-nocookie.com/embed/abc123"))
        assertNull(extractYoutubeVideoId("https://example.org/watch?v=abc123"))
    }

    @Test
    fun normalizesHtmlEntitiesAndUnwrapsGoogleRedirects() {
        assertEquals(
            normalizeComparableUrl("https://example.org/?a=1&amp;b=2#top"),
            normalizeComparableUrl("https://example.org/?a=1&b=2")
        )
        assertEquals(
            "https://www.bucketlistly.blog/posts/best-free-travel-images",
            unwrapRedirectUrl("https://www.google.com/url?sa=t&amp;url=https%3A%2F%2Fwww.bucketlistly.blog%2Fposts%2Fbest-free-travel-images&amp;ved=123")
        )
        assertEquals(
            "https://example.org/keep",
            unwrapRedirectUrl("https://example.org/keep")
        )
    }

    @Test
    fun collectsLinkUrlsOutsideCodeBlocks() {
        val nodes = com.sharkord.android.utils.MessageHtmlParser.parse(
            """<p>see <a href="https://youtu.be/abc123">video</a>, bare https://www.amazon.com/dp/B0BSHF7WHW. and <code><a href="https://ignored.test">x</a> https://ignored2.test</code></p>"""
        )
        assertEquals(
            listOf("https://youtu.be/abc123", "https://www.amazon.com/dp/B0BSHF7WHW"),
            collectMessageLinkUrls(nodes)
        )
    }

    @Test
    fun needsEnrichmentWhenDescriptionMissingOrPlaceholderImageUsed() {
        val ytMissingDesc = MessageMetadata(
            kind = "open_graph",
            url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            title = "Rick Astley - Never Gonna Give You Up",
            siteName = "YouTube",
            images = listOf("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg")
        )
        assertTrue(ytMissingDesc.needsEnrichment())

        val ytPlaceholder = ytMissingDesc.copy(
            description = "Official video",
            images = listOf("https://www.youtube.com/img/desktop/yt_1200.png")
        )
        assertTrue(ytPlaceholder.needsEnrichment())

        val merged = ytPlaceholder.mergeEnrichment(
            MessageMetadata(
                kind = "open_graph",
                url = ytPlaceholder.url,
                title = ytPlaceholder.title,
                description = "Official video",
                images = listOf("https://i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault.jpg")
            )
        )
        assertEquals(listOf("https://i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault.jpg"), merged.images)
        assertFalse(merged.needsEnrichment())
    }

    @Test
    fun extractsAmazonAndYouTubeWhatsAppOpenGraphTags() {
        val amazonHtml = """
            <html><head>
              <meta property="og:title" content="Apple MacBook Pro 16-inch" />
              <meta property="og:image" content="https://m.media-amazon.com/images/I/61fd2oCrvyL.jpg" />
              <meta property="og:description" content="Liquid Retina XDR display,
                  all-day battery life." />
              <meta property="og:site_name" content="Amazon.com" />
            </head></html>
        """.trimIndent()
        val amazon = LinkPreviewEnricher.extractFromHtml(amazonHtml, "https://www.amazon.com/dp/B0BSHF7WHW")!!
        assertEquals("Apple MacBook Pro 16-inch", amazon.title)
        assertEquals("Liquid Retina XDR display, all-day battery life.", amazon.description)
        assertEquals("Amazon.com", amazon.siteName)
        assertEquals(listOf("https://m.media-amazon.com/images/I/61fd2oCrvyL.jpg"), amazon.images)
    }

    @Test
    fun replacesGoogleRedirectNoticeMetadataWithDestination() {
        val googleWrapper = MessageMetadata(
            kind = "open_graph",
            url = "https://www.google.com/url?sa=t&url=https%3A%2F%2Fwww.bucketlistly.blog%2Fposts%2Fbest-free-travel-images",
            title = "Avviso di reindirizzamento",
            siteName = "google.com",
            favicons = listOf("/media-proxy?url=https%3A%2F%2Fwww.google.com%2Ffavicon.ico")
        )
        assertTrue(googleWrapper.needsEnrichment())
        val enriched = MessageMetadata(
            kind = "open_graph",
            url = "https://www.bucketlistly.blog/posts/best-free-travel-images",
            title = "9 BEST Websites to Find Free Travel Images",
            description = "Curated list of free travel photos",
            siteName = "BucketListly Blog",
            images = listOf("https://assets.bucketlistly.blog/main.jpg"),
            favicons = listOf("https://www.bucketlistly.blog/favicon.ico")
        )
        val merged = googleWrapper.mergeEnrichment(enriched)
        assertEquals("https://www.bucketlistly.blog/posts/best-free-travel-images", merged.url)
        assertEquals("9 BEST Websites to Find Free Travel Images", merged.title)
        assertEquals("BucketListly Blog", merged.siteName)
        assertEquals(listOf("https://assets.bucketlistly.blog/main.jpg"), merged.images)
        assertEquals(listOf("https://www.bucketlistly.blog/favicon.ico"), merged.favicons)
        assertFalse(merged.needsEnrichment())
    }

    @Test
    fun enrichesYoutuBeWithGenericTitleAndBoilerplateDescription() {
        val server = MessageMetadata(
            kind = "open_graph",
            url = "https://youtu.be/jHtBdrmVQqs",
            title = "- YouTube",
            description = "Enjoy the videos and music you love, upload original content, and share it all with friends, family, and the world on YouTube.",
            images = listOf("https://i.ytimg.com/vi/jHtBdrmVQqs/hqdefault.jpg")
        )
        assertTrue(server.needsEnrichment())
        val enriched = MessageMetadata(
            kind = "open_graph",
            url = server.url,
            title = "I MIGLIORI GIOCHI IN ARRIVO A GENNAIO",
            description = "Ecco la classifica dei giochi in uscita",
            siteName = "YouTube",
            images = listOf("https://i.ytimg.com/vi/jHtBdrmVQqs/maxresdefault.jpg")
        )
        val merged = server.mergeEnrichment(enriched)
        assertEquals("I MIGLIORI GIOCHI IN ARRIVO A GENNAIO", merged.title)
        assertEquals("Ecco la classifica dei giochi in uscita", merged.description)
        assertEquals("YouTube", merged.siteName)
        assertFalse(merged.needsEnrichment())
    }

    @Test
    fun extractsOpenGraphAndJsonLdProductMetadata() {
        val html = """
            <html><head>
              <meta content="https://cdn.example.com/item.jpg" property="og:image" />
              <meta property="og:site_name" content="ShopExample" />
              <link rel="icon" href="/favicon.ico" />
              <script type="application/ld+json">
                {"@context":"https://schema.org","@type":"Product","name":"Wireless Headphones","description":"Over-ear ANC","image":["//cdn.example.com/hd.jpg"],"offers":{"price":"99.99","priceCurrency":"EUR"}}
              </script>
            </head></html>
        """.trimIndent()
        val extracted = LinkPreviewEnricher.extractFromHtml(html, "https://shop.example.com/p/1")!!
        assertEquals("Wireless Headphones", extracted.title)
        assertEquals("ShopExample", extracted.siteName)
        assertEquals("€99.99 · Over-ear ANC", extracted.description)
        assertEquals(listOf("https://cdn.example.com/item.jpg"), extracted.images)
        assertEquals(listOf("https://shop.example.com/favicon.ico"), extracted.favicons)
    }

    @Test
    fun parsesOEmbedAndDiscoversYouTubeEndpoint() {
        val oEmbed = LinkPreviewEnricher.parseOEmbedJson(
            """{"title":"Demo Video","author_name":"Creator","provider_name":"YouTube","thumbnail_url":"https://i.ytimg.com/vi/abc/hqdefault.jpg"}""",
            "https://www.youtube.com/watch?v=abc"
        )!!
        assertEquals("Demo Video", oEmbed.title)
        assertEquals("Creator", oEmbed.description)
        assertEquals("YouTube", oEmbed.siteName)
        assertEquals(listOf("https://i.ytimg.com/vi/abc/hqdefault.jpg"), oEmbed.images)
        assertEquals(
            "https://www.youtube.com/oembed?url=https%3A%2F%2Fyoutu.be%2Fabc&format=json",
            LinkPreviewEnricher.discoverYouTubeOEmbedUrl("https://youtu.be/abc")
        )
        assertNull(LinkPreviewEnricher.discoverYouTubeOEmbedUrl("https://example.org/watch?v=1"))
    }

    @Test
    fun mergesEnrichmentOnlyIntoMissingOrGenericFields() {
        val server = MessageMetadata(
            kind = "fallback",
            url = "https://www.amazon.com/dp/B001",
            title = "Amazon",
            siteName = "Amazon"
        )
        assertTrue(server.needsEnrichment())
        val enriched = MessageMetadata(
            kind = "open_graph",
            url = server.url,
            title = "Mechanical Keyboard",
            description = "$79.99 · Tactile switches",
            siteName = "Other",
            images = listOf("https://m.media-amazon.com/images/kb.jpg")
        )
        val merged = server.mergeEnrichment(enriched)
        assertEquals("open_graph", merged.kind)
        assertEquals("Mechanical Keyboard", merged.title)
        assertEquals("Amazon", merged.siteName) // kept non-empty server siteName
        assertEquals("$79.99 · Tactile switches", merged.description)
        assertEquals(listOf("https://m.media-amazon.com/images/kb.jpg"), merged.images)
        assertFalse(merged.needsEnrichment())
    }
}
