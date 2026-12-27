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

    /**
     * Converts HTML message content to editable plain text (preserving line breaks
     * and custom emote `:shortcodes:`, never emitting `￼`).
     */
    fun toEditableText(html: String?): String {
        if (html.isNullOrBlank()) return ""
        val preProcessed = replaceImagesWithAltText(html)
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
        return toEditableText(html)
            .replace(Regex("""\s*\n+\s*"""), " ")
            .trim()
    }
}
