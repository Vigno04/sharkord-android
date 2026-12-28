package com.sharkord.android.utils

/**
 * Minimal, zero-dependency HTML AST and parser tailored for Sharkord message markup.
 *
 * Replaces fragile regex-based HTML rewriting and `HtmlCompat.fromHtml` quirks with a
 * deterministic tree that preserves whitespace verbatim inside `<pre>` / `<code>` blocks,
 * decodes HTML entities consistently on both JVM tests and Android, and exposes element
 * attributes regardless of attribute order.
 */
sealed interface HtmlNode {
    data class Text(val value: String) : HtmlNode
    data class Element(
        val tag: String,
        val attrs: Map<String, String> = emptyMap(),
        val children: List<HtmlNode> = emptyList()
    ) : HtmlNode {
        val dataType: String? get() = attrs["data-type"]?.lowercase()
    }
}

object MessageHtmlParser {
    private val voidTags = setOf("br", "img", "hr", "meta", "link", "input", "wbr")

    private val strayCrRegex = Regex("""\r(?=<br\b)|(?<=<br>)\r|(?<=<br/>)\r|(?<=<br />)\r""", RegexOption.IGNORE_CASE)
    private val brAndNewlineArtifactRegex = Regex("""(<br\s*/?>)\n|\n(<br\s*/?>)""", RegexOption.IGNORE_CASE)

    /**
     * Parses [html] into a list of top-level [HtmlNode]s.
     * Malformed or unclosed tags are handled gracefully without throwing.
     */
    fun parse(html: String?): List<HtmlNode> {
        if (html.isNullOrEmpty()) return emptyList()
        val normalizedHtml = html
            .replace("\r\n", "\n")
            .replace(strayCrRegex, "")
            .replace(brAndNewlineArtifactRegex) { m -> m.groupValues[1].ifEmpty { m.groupValues[2] } }
            .replace('\r', '\n')

        data class OpenElement(
            val tag: String,
            val attrs: Map<String, String>,
            val children: MutableList<HtmlNode> = mutableListOf()
        )

        val root = mutableListOf<HtmlNode>()
        val stack = ArrayDeque<OpenElement>()

        fun currentChildren(): MutableList<HtmlNode> = stack.lastOrNull()?.children ?: root

        fun appendText(raw: String) {
            if (raw.isEmpty()) return
            val decoded = decodeEntities(raw)
            val target = currentChildren()
            val last = target.lastOrNull()
            if (last is HtmlNode.Text) {
                target[target.lastIndex] = HtmlNode.Text(last.value + decoded)
            } else {
                target.add(HtmlNode.Text(decoded))
            }
        }

        fun closeElement(tagName: String) {
            val matchIndex = stack.indexOfLast { it.tag == tagName }
            if (matchIndex == -1) return
            while (stack.size > matchIndex) {
                val closed = stack.removeLast()
                currentChildren().add(HtmlNode.Element(closed.tag, closed.attrs, closed.children))
            }
        }

        var i = 0
        val len = normalizedHtml.length
        while (i < len) {
            val lt = normalizedHtml.indexOf('<', i)
            if (lt == -1) {
                appendText(normalizedHtml.substring(i))
                break
            }
            if (lt > i) {
                appendText(normalizedHtml.substring(i, lt))
            }

            // HTML comment: <!-- ... -->
            if (normalizedHtml.startsWith("<!--", lt)) {
                val commentEnd = normalizedHtml.indexOf("-->", lt + 4)
                i = if (commentEnd == -1) len else commentEnd + 3
                continue
            }

            val gt = findTagEnd(normalizedHtml, lt + 1)
            if (gt == -1) {
                // Lone '<' with no closing '>' — treat as literal text
                appendText(normalizedHtml.substring(lt))
                break
            }

            val inside = normalizedHtml.substring(lt + 1, gt).trim()
            i = gt + 1

            if (inside.isEmpty()) continue

            if (inside.startsWith("/")) {
                val closeTag = inside.substring(1).trim().takeWhile { !it.isWhitespace() && it != '/' }.lowercase()
                if (closeTag.isNotEmpty()) {
                    closeElement(closeTag)
                }
                continue
            }

            val selfClosing = inside.endsWith("/")
            val tagBody = if (selfClosing) inside.dropLast(1).trimEnd() else inside
            val nameEnd = tagBody.indexOfFirst { it.isWhitespace() }
            val tagName = (if (nameEnd == -1) tagBody else tagBody.substring(0, nameEnd)).lowercase()
            if (tagName.isEmpty() || !tagName[0].isLetter()) {
                // Not a valid HTML tag (e.g. "< 3" or "<5") — keep literal text
                appendText(normalizedHtml.substring(lt, gt + 1))
                continue
            }

            val attrs = if (nameEnd == -1) {
                emptyMap()
            } else {
                parseAttributes(tagBody.substring(nameEnd + 1))
            }

            if (selfClosing || tagName in voidTags) {
                currentChildren().add(HtmlNode.Element(tagName, attrs, emptyList()))
            } else {
                stack.addLast(OpenElement(tagName, attrs))
            }
        }

        while (stack.isNotEmpty()) {
            val closed = stack.removeLast()
            currentChildren().add(HtmlNode.Element(closed.tag, closed.attrs, closed.children))
        }

        return root
    }

    /**
     * Finds the index of the closing `>` for a tag starting at [start], respecting
     * single- and double-quoted attribute values that may contain `>`.
     */
    private fun findTagEnd(html: String, start: Int): Int {
        var i = start
        var quote: Char = 0.toChar()
        while (i < html.length) {
            val ch = html[i]
            if (quote != 0.toChar()) {
                if (ch == quote) quote = 0.toChar()
            } else {
                when (ch) {
                    '"', '\'' -> quote = ch
                    '>' -> return i
                }
            }
            i++
        }
        return -1
    }

    private fun parseAttributes(raw: String): Map<String, String> {
        val attrs = LinkedHashMap<String, String>()
        var i = 0
        val len = raw.length
        while (i < len) {
            while (i < len && raw[i].isWhitespace()) i++
            if (i >= len) break

            val nameStart = i
            while (i < len && !raw[i].isWhitespace() && raw[i] != '=' && raw[i] != '/') i++
            val name = raw.substring(nameStart, i).lowercase()
            if (name.isEmpty()) {
                i++
                continue
            }

            while (i < len && raw[i].isWhitespace()) i++
            if (i >= len || raw[i] != '=') {
                attrs[name] = ""
                continue
            }
            i++ // skip '='
            while (i < len && raw[i].isWhitespace()) i++
            if (i >= len) {
                attrs[name] = ""
                break
            }

            val quote = raw[i]
            val value = if (quote == '"' || quote == '\'') {
                i++
                val valStart = i
                val valEnd = raw.indexOf(quote, valStart)
                if (valEnd == -1) {
                    i = len
                    raw.substring(valStart)
                } else {
                    i = valEnd + 1
                    raw.substring(valStart, valEnd)
                }
            } else {
                val valStart = i
                while (i < len && !raw[i].isWhitespace() && raw[i] != '>') i++
                raw.substring(valStart, i)
            }
            attrs[name] = decodeEntities(value)
        }
        return attrs
    }

    /**
     * Decodes standard HTML character entities and numeric references (`&#123;`, `&#x7B;`).
     */
    fun decodeEntities(text: String): String {
        if (!text.contains('&')) return text
        val out = StringBuilder(text.length)
        var i = 0
        val len = text.length
        while (i < len) {
            val ch = text[i]
            if (ch == '&') {
                val semi = text.indexOf(';', i + 1)
                if (semi != -1 && semi - i <= 12) {
                    val entity = text.substring(i + 1, semi)
                    val decoded = decodeSingleEntity(entity)
                    if (decoded != null) {
                        out.append(decoded)
                        i = semi + 1
                        continue
                    }
                }
            }
            out.append(ch)
            i++
        }
        return out.toString()
    }

    private fun decodeSingleEntity(entity: String): String? = when {
        entity == "amp" -> "&"
        entity == "lt" -> "<"
        entity == "gt" -> ">"
        entity == "quot" -> "\""
        entity == "apos" -> "'"
        entity == "nbsp" -> " "
        entity.startsWith("#x", ignoreCase = true) -> {
            val codePoint = entity.substring(2).toIntOrNull(16)
            if (codePoint != null && Character.isValidCodePoint(codePoint)) {
                String(Character.toChars(codePoint))
            } else null
        }
        entity.startsWith("#") -> {
            val codePoint = entity.substring(1).toIntOrNull(10)
            if (codePoint != null && Character.isValidCodePoint(codePoint)) {
                String(Character.toChars(codePoint))
            } else null
        }
        else -> null
    }
}
