package com.sharkord.android

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.sharkord.android.ui.components.AnimatedImageDetector
import com.sharkord.android.ui.home.components.EmojiMapper
import com.sharkord.android.ui.home.components.chat.extractEmojiShortcodeQuery
import com.sharkord.android.utils.HtmlNode
import com.sharkord.android.utils.MessageHtmlParser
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
        val input = """<a href="https://example.com/:pepe:">https://example.com/:pepe:</a> <code>:smile:</code> <pre><code>:pepe:</code></pre> :pepe: :smile:"""
        val output = EmojiMapper.replaceShortcodes(input) { name ->
            if (name == "pepe" || name == "smile") "<img alt=\":$name:\">" else null
        }
        assertEquals(
            """<a href="https://example.com/:pepe:">https://example.com/:pepe:</a> <code>:smile:</code> <pre><code>:pepe:</code></pre> <img alt=":pepe:"> <img alt=":smile:">""",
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
        assertEquals("hello :party_parrot: world", MessageHtmlUtils.toEditableText(html))
        assertEquals("hello :party_parrot: world", MessageHtmlUtils.toPlainPreview(html))

        val reversedAttrs = """<span data-name="pepe" data-type="emoji"><img src="/public/pepe.webp" alt="pepe"></span>"""
        assertEquals(":pepe:", MessageHtmlUtils.toEditableText(reversedAttrs))

        val standaloneImg = """<p>hi <img src="/public/a.png" alt="wave" class="emoji-image"></p>"""
        assertEquals("hi :wave:", MessageHtmlUtils.toEditableText(standaloneImg))

        val emptyAltImg = """<p>hi <img src="/public/a.png"></p>"""
        assertEquals("hi ", MessageHtmlUtils.toEditableText(emptyAltImg))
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
    fun messageHtmlUtils_toEditableTextPreservesFormattingAndMultilineCode() {
        assertEquals(
            "see **this** and *that* and `code`",
            MessageHtmlUtils.toEditableText("<p>see <strong>this</strong> and <em>that</em> and <code>code</code></p>")
        )
        assertEquals(
            "***both*** and `**literal**`",
            MessageHtmlUtils.toEditableText("<p><strong><em>both</em></strong> and <code>**literal**</code></p>")
        )
        assertEquals(
            "```\nval x = 1\n```",
            MessageHtmlUtils.toEditableText("<p><pre><code>val x = 1</code></pre></p>")
        )
        assertEquals(
            "```\ndef f(x):\n    if x:\n        return 1\n```",
            MessageHtmlUtils.toEditableText("<pre><code>def f(x):\n    if x:\n        return 1</code></pre>")
        )
        assertEquals(
            "```\ndef f(x):\n    if x:\n        return 1\n```",
            MessageHtmlUtils.toEditableText("<pre><code>def f(x):<br>    if x:<br>        return 1</code></pre>")
        )
        assertEquals(
            "```\n    print(x)\n```",
            MessageHtmlUtils.toEditableText("<pre><code>    print(x)</code></pre>")
        )
        assertEquals(
            "```\n\treturn 1\n```",
            MessageHtmlUtils.toEditableText("<pre>\treturn 1</pre>")
        )
        assertEquals(
            "```\na\n\nb\n```",
            MessageHtmlUtils.toEditableText("<pre><code>a\n\nb</code></pre>")
        )
        assertEquals(
            "`a  b`",
            MessageHtmlUtils.toEditableText("<code>a  b</code>")
        )
        assertEquals(
            "line 1\nline 2",
            MessageHtmlUtils.toEditableText("<p>line 1</p><p>line 2</p>")
        )
    }

    @Test
    fun messageHtmlUtils_preservesNamedLinksInMarkdownRoundTrip() {
        assertEquals(
            "check [my site](https://example.com) and https://other.test",
            MessageHtmlUtils.toEditableText(
                """check <a href="https://example.com">my site</a> and <a href="https://other.test">https://other.test</a>"""
            )
        )
        assertEquals(
            "[**my** site](https://example.com)",
            MessageHtmlUtils.toEditableText(
                """<a href="https://example.com"><strong>my</strong> site</a>"""
            )
        )
        assertEquals(
            "[my site](https://example.com?a=1&b=2)",
            MessageHtmlUtils.toEditableText(
                """<a href="https://example.com?a=1&amp;b=2">my site</a>"""
            )
        )
        assertEquals(
            """<pre><code>&lt;a href="https://example.com"&gt;x&lt;/a&gt;</code></pre>""",
            MessageHtmlUtils.markdownToHtml("```\n&lt;a href=\"https://example.com\"&gt;x&lt;/a&gt;\n```")
        )
        assertEquals(
            """check <a target="_blank" rel="noopener noreferrer nofollow" href="https://example.com">my site</a>""",
            MessageHtmlUtils.markdownToHtml("check [my site](https://example.com)")
        )
        assertEquals(
            """<code>[my site](https://example.com)</code>""",
            MessageHtmlUtils.markdownToHtml("`[my site](https://example.com)`")
        )
    }

    @Test
    fun messageHtmlParser_handlesAnyAttributeOrderEntitiesAndLiteralBrackets() {
        val nodes = MessageHtmlParser.parse(
            """<p><span data-user-id="7" data-type="mention" class="mention">@alice</span> [[LINK|https://evil|fake]] &lt;T&gt;</p>"""
        )
        val p = nodes.single() as HtmlNode.Element
        assertEquals("p", p.tag)
        val span = p.children[0] as HtmlNode.Element
        assertEquals("mention", span.dataType)
        assertEquals("7", span.attrs["data-user-id"])
        val trailingText = p.children[1] as HtmlNode.Text
        assertEquals(" [[LINK|https://evil|fake]] <T>", trailingText.value)
    }

    @Test
    fun messageHtmlUtils_autoLinksWithoutSwallowingClosingTags() {
        assertEquals(
            """<strong><a target="_blank" rel="noopener noreferrer nofollow" href="https://example.com">https://example.com</a></strong>""",
            MessageHtmlUtils.autoLinkOutsideCode("<strong>https://example.com</strong>")
        )
        assertEquals(
            """literal [[LINK|<a target="_blank" rel="noopener noreferrer nofollow" href="https://example.com">https://example.com</a>|fake]]""",
            MessageHtmlUtils.autoLinkOutsideCode("literal [[LINK|https://example.com|fake]]")
        )
        assertEquals(
            """(<a target="_blank" rel="noopener noreferrer nofollow" href="https://en.wikipedia.org/wiki/Foo_(bar)">https://en.wikipedia.org/wiki/Foo_(bar)</a>).""",
            MessageHtmlUtils.autoLinkOutsideCode("(https://en.wikipedia.org/wiki/Foo_(bar)).")
        )
    }

    @Test
    fun messageHtmlUtils_formatsBoldAndItalicUrlsWithoutSwallowingDelimiters() {
        val md = "and **https://example.net** and _https://example.org/a_b_c_"
        val html = MessageHtmlUtils.markdownToHtml(md)
        assertEquals(
            "and <strong>https://example.net</strong> and <em>https://example.org/a_b_c</em>",
            html
        )
        assertEquals(
            """and <strong><a target="_blank" rel="noopener noreferrer nofollow" href="https://example.net">https://example.net</a></strong> and <em><a target="_blank" rel="noopener noreferrer nofollow" href="https://example.org/a_b_c">https://example.org/a_b_c</a></em>""",
            MessageHtmlUtils.autoLinkOutsideCode(html)
        )
    }

    @Test
    fun messageHtmlUtils_normalizesCrlfAndStrayBrNewlineArtifacts() {
        assertEquals(
            "<p>line1<br>line2</p>",
            MessageHtmlUtils.toParagraphHtml("line1\r\nline2")
        )
        assertEquals(
            "```\n    print(x)\ndef f(x):\n    return 1\n```",
            MessageHtmlUtils.toEditableText("<pre><code>    print(x)\r<br>def f(x):<br>\n    return 1</code></pre>")
        )
        assertEquals(
            "```\na\n\nb\n```",
            MessageHtmlUtils.toEditableText("<pre><code>a\n\nb</code></pre>")
        )
    }

    @Test
    fun messageHtmlUtils_splitMessageBlocksPreservesBlankLinesAroundCodeBlocks() {
        // Single separator breaks around <pre> are removed cleanly
        val singleSep = MessageHtmlUtils.splitMessageBlocks(
            MessageHtmlParser.parse("<p>before<br><pre><code>code</code></pre><br>after</p>")
        )
        assertEquals(3, singleSep.size)
        val beforeSingle = singleSep[0] as MessageHtmlUtils.MessageBlock.RichText
        val codeSingle = singleSep[1] as MessageHtmlUtils.MessageBlock.CodeBlock
        val afterSingle = singleSep[2] as MessageHtmlUtils.MessageBlock.RichText
        assertEquals(listOf(HtmlNode.Text("before")), beforeSingle.nodes)
        assertEquals("code", codeSingle.code)
        assertEquals(listOf(HtmlNode.Text("after")), afterSingle.nodes)

        // Multiple blank lines before/after <pre> are preserved (only 1 separator dropped)
        val extraBlanks = MessageHtmlUtils.splitMessageBlocks(
            MessageHtmlParser.parse("<p>before<br><br><br><pre><code>code</code></pre><br><br><br>after</p>")
        )
        assertEquals(3, extraBlanks.size)
        val beforeMulti = (extraBlanks[0] as MessageHtmlUtils.MessageBlock.RichText).nodes
        val afterMulti = (extraBlanks[2] as MessageHtmlUtils.MessageBlock.RichText).nodes
        assertEquals(2, beforeMulti.count { it is HtmlNode.Element && it.tag == "br" })
        assertEquals(2, afterMulti.count { it is HtmlNode.Element && it.tag == "br" })
    }

    @Test
    fun messageHtmlUtils_preservesListsAndBlockquotes() {
        assertEquals(
            "- one\n- two",
            MessageHtmlUtils.toEditableText("<ul><li>one</li><li>two</li></ul>")
        )
        assertEquals(
            "one two",
            MessageHtmlUtils.toPlainPreview("<ul><li>one</li><li>two</li></ul>")
        )
        assertEquals(
            "> quoted line\n> second line",
            MessageHtmlUtils.toEditableText("<blockquote>quoted line<br>second line</blockquote>")
        )
    }

    @Test
    fun messageHtmlUtils_toPlainPreviewCollapsesWhitespaceAndDecodesEntities() {
        assertEquals(
            "def f(x): if x: return 1",
            MessageHtmlUtils.toPlainPreview("<pre><code>def f(x):\n    if x:\n        return 1</code></pre>")
        )
        assertEquals(
            "a < b & c",
            MessageHtmlUtils.toPlainPreview("<p>a &lt; b &amp; c</p>")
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
