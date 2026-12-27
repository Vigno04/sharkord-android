package com.sharkord.android

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.sharkord.android.ui.components.AnimatedImageDetector
import com.sharkord.android.ui.home.components.EmojiMapper
import com.sharkord.android.ui.home.components.chat.extractEmojiShortcodeQuery
import com.sharkord.android.utils.MessageHtmlUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

class EmojiFeaturesTest {

    companion object {
        @JvmStatic
        @BeforeClass
        fun loadShortcodes() {
            val rawFile = listOf(
                File("src/main/res/raw/emoji_shortcodes.json"),
                File("app/src/main/res/raw/emoji_shortcodes.json")
            ).first { it.exists() }
            val type = object : TypeToken<Map<String, String>>() {}.type
            val map: Map<String, String> = Gson().fromJson(rawFile.readText(), type)
            EmojiMapper.setEntries(map)
        }
    }

    @Test
    fun emojiMapper_resolvesTiptapAndGithubShortcodes() {
        assertEquals("😄", EmojiMapper.map("grinning_face_with_closed_eyes"))
        assertEquals("😄", EmojiMapper.map(":grinning_face_with_closed_eyes:"))
        assertEquals("😄", EmojiMapper.map("smile"))
        assertEquals("👍", EmojiMapper.map("+1"))
        assertEquals("👍", EmojiMapper.map("thumbsup"))
        assertEquals("🇭", EmojiMapper.map("regional_indicator_h"))
        assertEquals("🇦", EmojiMapper.map("regional_indicator_a"))
        // Unknown shortcodes fall back to input
        assertEquals("not_a_real_emoji_xyz", EmojiMapper.map("not_a_real_emoji_xyz"))
    }

    @Test
    fun emojiMapper_searchDeduplicatesAndRanksPrefixMatches() {
        val results = EmojiMapper.search("smile", limit = 10)
        assertTrue(results.isNotEmpty())
        assertEquals("smile", results.first().shortcode)
        assertEquals("😄", results.first().emoji)
        // Deduplicated by unicode glyph
        assertEquals(results.size, results.map { it.emoji }.toSet().size)
    }

    @Test
    fun emojiMapper_replaceStandardShortcodesPreservesUrlsAndHtmlTags() {
        val input = """Hello :smile: check <a href="https://example.com/:smile:">https://example.com/:smile:</a> and <img alt=":smile:" src="x">"""
        val output = EmojiMapper.replaceStandardShortcodes(input)
        assertEquals(
            """Hello 😄 check <a href="https://example.com/:smile:">https://example.com/:smile:</a> and <img alt=":smile:" src="x">""",
            output
        )
    }

    @Test
    fun emojiMapper_replaceShortcodesPrioritizesCustomAndProtectsHtml() {
        val input = """<a href="https://example.com/:pepe:">https://example.com/:pepe:</a> :pepe: :smile:"""
        val output = EmojiMapper.replaceShortcodes(input) { name ->
            if (name == "pepe" || name == "smile") "<img alt=\":$name:\">" else null
        }
        assertEquals(
            """<a href="https://example.com/:pepe:">https://example.com/:pepe:</a> <img alt=":pepe:"> <img alt=":smile:">""",
            output
        )
    }

    @Test
    fun animatedImageDetector_detectsGifAndAnimatedWebp() {
        val gif89a = "GIF89a\u0001\u0000".toByteArray(Charsets.US_ASCII)
        val gif87a = "GIF87a\u0001\u0000".toByteArray(Charsets.US_ASCII)
        assertTrue(AnimatedImageDetector.isAnimatedBytes(gif89a))
        assertTrue(AnimatedImageDetector.isAnimatedBytes(gif87a))

        val animatedWebp = ByteArray(24)
        "RIFF".toByteArray().copyInto(animatedWebp, 0)
        "WEBP".toByteArray().copyInto(animatedWebp, 8)
        "VP8X".toByteArray().copyInto(animatedWebp, 12)
        animatedWebp[20] = 0x02 // animation flag set
        assertTrue(AnimatedImageDetector.isAnimatedBytes(animatedWebp))

        val staticWebp = animatedWebp.copyOf()
        staticWebp[20] = 0x00 // animation flag clear
        assertFalse(AnimatedImageDetector.isAnimatedBytes(staticWebp))

        val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        assertFalse(AnimatedImageDetector.isAnimatedBytes(pngHeader))
    }

    @Test
    fun messageHtmlUtils_replacesCustomEmoteHtmlWithShortcodes() {
        val html = """<p>hello <span class="emoji-image" data-type="emoji" data-name="party_parrot"><img src="https://srv/public/p.gif" alt=":party_parrot:" class="emoji-image"></span> world</p>"""
        val replaced = MessageHtmlUtils.replaceImagesWithAltText(html)
        assertEquals("<p>hello :party_parrot: world</p>", replaced)

        val reversedAttrs = """<span data-name="pepe" data-type="emoji"><img src="/public/pepe.webp" alt="pepe"></span>"""
        assertEquals(":pepe:", MessageHtmlUtils.replaceImagesWithAltText(reversedAttrs))

        val standaloneImg = """<p>hi <img src="/public/a.png" alt="wave" class="emoji-image"></p>"""
        assertEquals("<p>hi :wave:</p>", MessageHtmlUtils.replaceImagesWithAltText(standaloneImg))

        val emptyAltImg = """<p>hi <img src="/public/a.png"></p>"""
        assertEquals("<p>hi </p>", MessageHtmlUtils.replaceImagesWithAltText(emptyAltImg))
    }

    @Test
    fun messageHtmlUtils_escapesPlainTextBeforeAddingMarkup() {
        assertEquals(
            "List&lt;String&gt; names &amp; if a &lt;b then c",
            MessageHtmlUtils.escapeHtml("List<String> names & if a <b then c")
        )
        assertEquals("&quot;quoted&quot; &#39;text&#39;", MessageHtmlUtils.escapeHtml("\"quoted\" 'text'"))
    }

    @Test
    fun extractEmojiShortcodeQuery_handlesValidAndInvalidInputs() {
        assertEquals(0 to "gr", extractEmojiShortcodeQuery(":gr"))
        assertEquals(6 to "smile", extractEmojiShortcodeQuery("hello :smile"))
        assertNull(extractEmojiShortcodeQuery(":a"))
        assertNull(extractEmojiShortcodeQuery("12:30"))
        assertNull(extractEmojiShortcodeQuery("https://example.com"))
        assertNull(extractEmojiShortcodeQuery("hello :smile: "))
        assertNull(extractEmojiShortcodeQuery("hello :smile:"))
    }

    @Test
    fun messageHtmlUtils_convertsMarkdownToHtmlSafely() {
        assertEquals(
            "<strong>bold</strong> and <em>italic</em> and ~~strike~~ and <code>code</code>",
            MessageHtmlUtils.markdownToHtml("**bold** and *italic* and ~~strike~~ and `code`")
        )
        assertEquals(
            "keep foo_bar_baz and https://example.com/a_b_c untouched",
            MessageHtmlUtils.markdownToHtml("keep foo_bar_baz and https://example.com/a_b_c untouched")
        )
        assertEquals(
            "<code>**not bold**</code>",
            MessageHtmlUtils.markdownToHtml("`**not bold**`")
        )
        assertEquals(
            "<pre><code>val x = 1</code></pre>",
            MessageHtmlUtils.markdownToHtml("```kotlin\nval x = 1\n```")
        )
    }

    @Test
    fun messageHtmlUtils_restoresHtmlFormattingToMarkdownForEditing() {
        assertEquals(
            "<p>see **this** and *that* and `code`</p>",
            MessageHtmlUtils.restoreFormattingToMarkdown("<p>see <strong>this</strong> and <em>that</em> and <code>code</code></p>")
        )
        assertEquals(
            "<p>***both*** and `**literal**`</p>",
            MessageHtmlUtils.restoreFormattingToMarkdown("<p><strong><em>both</em></strong> and <code>**literal**</code></p>")
        )
        assertEquals(
            "<p>```<br>val x = 1<br>```</p>",
            MessageHtmlUtils.restoreFormattingToMarkdown("<p><pre><code>val x = 1</code></pre></p>")
        )
    }

    @Test
    fun messageHtmlUtils_rewritesCodeTagsToTtForAndroidHtml() {
        assertEquals(
            "<p>use <tt>foo()</tt> and <tt>bar</tt></p>",
            MessageHtmlUtils.prepareCodeTagsForAndroidHtml("<p>use <code>foo()</code> and <pre><code>bar</code></pre></p>")
        )
    }

    @Test
    fun trpcProtocol_serializesExplicitJsonNullFields() {
        val input = com.google.gson.JsonObject().apply {
            addProperty("name", "My Server")
            add("password", com.google.gson.JsonNull.INSTANCE)
        }
        val json = com.sharkord.android.data.network.TrpcProtocol.buildMutation(1, "others.updateSettings", input)
        assertTrue(json.contains("\"password\":null"))
    }
}
