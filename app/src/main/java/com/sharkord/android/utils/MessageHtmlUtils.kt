package com.sharkord.android.utils

import androidx.core.text.HtmlCompat

/**
 * Shared utilities for converting Sharkord HTML message content into editable text
 * or plain-text previews while preserving custom emote shortcodes instead of
 * emitting the U+FFFC object replacement character (￼).
 */
object MessageHtmlUtils {
    /**
     * Escapes plain text before it is wrapped in Sharkord HTML markup.
     * This prevents typed sequences such as `<String>` from being interpreted as tags.
     */
    fun escapeHtml(text: String): String = buildString(text.length) {
        for (char in text) {
            when (char) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(char)
            }
        }
    }

    private val fencedCodeRegex = Regex("""```(?:[a-zA-Z0-9_+-]+)?\r?\n?([\s\S]*?)```""")
    private val inlineCodeRegex = Regex("""`([^`\n]+)`""")
    private val urlProtectRegex = Regex("""https?://\S+""")
    private val boldRegex = Regex("""\*\*([^\s*](?:.*?[^\s*])?)\*\*""")
    private val italicAsteriskRegex = Regex("""(?<!\*)\*([^\s*](?:[^*\n]*?[^\s*])?)\*(?!\*)""")
    private val italicUnderscoreRegex = Regex("""(?<![\w])_([^\s_](?:[^_\n]*?[^\s_])?)_(?![\w])""")

    /**
     * Converts basic Markdown formatting (`**bold**`, `*italic*`, `_italic_`,
     * `` `code` ``, and fenced code blocks) in already-HTML-escaped plain text
     * into Sharkord-compatible HTML tags while leaving URLs and code contents untouched.
     * Note: `~~strike~~` is intentionally left as-is because Sharkord server strips `<s>`.
     */
    fun markdownToHtml(escapedText: String): String {
        if (escapedText.isEmpty()) return escapedText

        val placeholders = mutableListOf<String>()
        fun stash(html: String): String {
            val token = "\uE000MD${placeholders.size}\uE001"
            placeholders.add(html)
            return token
        }

        var text = fencedCodeRegex.replace(escapedText) { m ->
            stash("<pre><code>${m.groupValues[1].trim('\r', '\n')}</code></pre>")
        }
        text = inlineCodeRegex.replace(text) { m ->
            stash("<code>${m.groupValues[1]}</code>")
        }
        text = urlProtectRegex.replace(text) { m ->
            stash(m.value)
        }

        text = boldRegex.replace(text) { m -> "<strong>${m.groupValues[1]}</strong>" }
        text = italicAsteriskRegex.replace(text) { m -> "<em>${m.groupValues[1]}</em>" }
        text = italicUnderscoreRegex.replace(text) { m -> "<em>${m.groupValues[1]}</em>" }

        for (i in placeholders.indices) {
            text = text.replace("\uE000MD$i\uE001", placeholders[i])
        }
        return text
    }

    private val emojiSpanWithImgRegex = Regex(
        """<span\b[^>]*data-type=["']emoji["'][^>]*>\s*<img\b[^>]*>\s*</span>""",
        RegexOption.IGNORE_CASE
    )
    private val imgTagRegex = Regex("""<img\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val dataNameAttrRegex = Regex("""data-name=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val altAttrRegex = Regex("""alt=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val classAttrRegex = Regex("""class=["']([^"']+)["']""", RegexOption.IGNORE_CASE)

    /**
     * Replaces custom emoji `<span><img></span>` and standalone `<img>` tags in [html]
     * with their `:shortcode:` / `alt` text so `HtmlCompat.fromHtml` does not turn
     * `<img>` tags into `\uFFFC` (￼).
     */
    internal fun replaceImagesWithAltText(html: String): String {
        if (html.isEmpty() || (!html.contains("<img", ignoreCase = true) && !html.contains("data-type", ignoreCase = true))) {
            return html
        }

        // First handle <span ... data-type="emoji" ...><img ...></span>
        var result = emojiSpanWithImgRegex.replace(html) { match ->
            val block = match.value
            val dataName = dataNameAttrRegex.find(block)?.groupValues?.get(1)?.trim()
            if (!dataName.isNullOrEmpty()) {
                return@replace ensureShortcodeColons(dataName)
            }
            val alt = altAttrRegex.find(block)?.groupValues?.get(1)?.trim()
            if (!alt.isNullOrEmpty()) {
                return@replace ensureShortcodeColons(alt)
            }
            ""
        }

        // Then handle any remaining standalone <img> tags
        result = imgTagRegex.replace(result) { match ->
            val tag = match.value
            val alt = altAttrRegex.find(tag)?.groupValues?.get(1)?.trim() ?: ""
            if (alt.isEmpty()) return@replace ""
            val clazz = classAttrRegex.find(tag)?.groupValues?.get(1) ?: ""
            if (clazz.contains("emoji", ignoreCase = true)) {
                ensureShortcodeColons(alt)
            } else {
                alt
            }
        }

        return result
    }

    private fun ensureShortcodeColons(raw: String): String {
        val cleaned = raw.trim().removeSurrounding(":")
        return if (cleaned.isEmpty()) "" else ":$cleaned:"
    }

    private val preCodeTagRegex = Regex("""<pre\b[^>]*>\s*<code\b[^>]*>([\s\S]*?)</code>\s*</pre>""", RegexOption.IGNORE_CASE)
    private val preTagRegex = Regex("""<pre\b[^>]*>([\s\S]*?)</pre>""", RegexOption.IGNORE_CASE)
    private val codeTagRegex = Regex("""<code\b[^>]*>([\s\S]*?)</code>""", RegexOption.IGNORE_CASE)
    private val strongTagRegex = Regex("""<(?:strong|b)\b[^>]*>([\s\S]*?)</(?:strong|b)>""", RegexOption.IGNORE_CASE)
    private val emTagRegex = Regex("""<(?:em|i)\b[^>]*>([\s\S]*?)</(?:em|i)>""", RegexOption.IGNORE_CASE)
    private val openCodeOrPreRegex = Regex("""<(?:pre|code)\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val closeCodeOrPreRegex = Regex("""</(?:pre|code)>""", RegexOption.IGNORE_CASE)

    /**
     * Converts Sharkord HTML formatting tags (`<pre><code>`, `<code>`, `<strong>`/`<b>`,
     * `<em>`/`<i>`) back into Markdown syntax so editing a formatted message preserves
     * its formatting when re-sent.
     */
    internal fun restoreFormattingToMarkdown(html: String): String {
        if (html.isEmpty() || !html.contains('<')) return html

        val placeholders = mutableListOf<String>()
        fun stash(md: String): String {
            val token = "\uE000RT${placeholders.size}\uE001"
            placeholders.add(md)
            return token
        }

        var result = preCodeTagRegex.replace(html) { m ->
            stash("```<br>${m.groupValues[1].trim()}<br>```")
        }
        result = preTagRegex.replace(result) { m ->
            stash("```<br>${m.groupValues[1].trim()}<br>```")
        }
        result = codeTagRegex.replace(result) { m ->
            stash("`${m.groupValues[1]}`")
        }
        result = strongTagRegex.replace(result) { m -> "**${m.groupValues[1]}**" }
        result = emTagRegex.replace(result) { m -> "*${m.groupValues[1]}*" }

        for (i in placeholders.indices) {
            result = result.replace("\uE000RT$i\uE001", placeholders[i])
        }
        return result
    }

    /**
     * Android's `HtmlCompat.fromHtml` does not attach `TypefaceSpan("monospace")` to
     * `<code>` or `<pre>` tags, only to `<tt>`. Rewrites `<pre><code>` / `<code>` / `<pre>`
     * to `<tt>` so inline code and code blocks render in monospace.
     */
    fun prepareCodeTagsForAndroidHtml(html: String): String {
        if (html.isEmpty() || (!html.contains("<code", ignoreCase = true) && !html.contains("<pre", ignoreCase = true))) {
            return html
        }
        var result = preCodeTagRegex.replace(html) { m -> "<tt>${m.groupValues[1]}</tt>" }
        result = openCodeOrPreRegex.replace(result, "<tt>")
        result = closeCodeOrPreRegex.replace(result, "</tt>")
        return result
    }

    private val protectedHtmlBlockRegex = Regex(
        """<pre\b[^>]*>[\s\S]*?</pre>|<code\b[^>]*>[\s\S]*?</code>|<a\b[^>]*>[\s\S]*?</a>""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Auto-links raw URLs matched by [urlRegex] while skipping `<pre>`, `<code>`,
     * and existing `<a>` blocks so code snippets containing URLs are not mangled.
     */
    fun autoLinkOutsideCode(html: String, urlRegex: Regex): String {
        if (html.isEmpty() || !html.contains("http", ignoreCase = true)) return html
        val out = StringBuilder(html.length)
        var lastIndex = 0
        for (match in protectedHtmlBlockRegex.findAll(html)) {
            if (match.range.first > lastIndex) {
                val segment = html.substring(lastIndex, match.range.first)
                out.append(urlRegex.replace(segment) { m ->
                    val url = m.value
                    """<a target="_blank" rel="noopener noreferrer nofollow" href="$url">$url</a>"""
                })
            }
            out.append(match.value)
            lastIndex = match.range.last + 1
        }
        if (lastIndex < html.length) {
            val segment = html.substring(lastIndex)
            out.append(urlRegex.replace(segment) { m ->
                val url = m.value
                """<a target="_blank" rel="noopener noreferrer nofollow" href="$url">$url</a>"""
            })
        }
        return out.toString()
    }

    /**
     * Converts HTML message content to editable Markdown text (preserving line breaks,
     * formatting tags as Markdown, and custom emote `:shortcodes:`, never emitting `￼`).
     */
    fun toEditableText(html: String?): String {
        if (html.isNullOrBlank()) return ""
        val preProcessed = restoreFormattingToMarkdown(replaceImagesWithAltText(html))
        return HtmlCompat.fromHtml(preProcessed, HtmlCompat.FROM_HTML_MODE_COMPACT)
            .toString()
            .replace("\uFFFC", "")
            .trim()
    }

    /**
     * Converts HTML message content to a single-line plain preview suitable for
     * reply bars, edit bars, pinned messages, and notifications.
     */
    fun toPlainPreview(html: String?): String {
        if (html.isNullOrBlank()) return ""
        val preProcessed = replaceImagesWithAltText(html)
        return HtmlCompat.fromHtml(preProcessed, HtmlCompat.FROM_HTML_MODE_COMPACT)
            .toString()
            .replace("\uFFFC", "")
            .replace(Regex("""\s*\n+\s*"""), " ")
            .trim()
    }
}
