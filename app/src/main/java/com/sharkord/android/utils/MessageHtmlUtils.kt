package com.sharkord.android.utils

/**
 * Shared utilities for converting between plain Markdown text and Sharkord HTML
 * message content using [MessageHtmlParser] instead of fragile regex rewriting or
 * `HtmlCompat.fromHtml`.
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

    /**
     * Wraps formatted message HTML in `<p>...</p>` with normalized line endings so
     * pasted Windows CRLF (`\r\n`) never turns into `\r<br>` double line breaks.
     */
    fun toParagraphHtml(content: String): String {
        val normalized = content.replace("\r\n", "\n").replace('\r', '\n')
        return "<p>${normalized.replace("\n", "<br>")}</p>"
    }

    private val fencedCodeRegex = Regex("""```(?:[a-zA-Z0-9_+-]+)?\r?\n?([\s\S]*?)```""")
    private val inlineCodeRegex = Regex("""`([^`\n]+)`""")
    private val markdownLinkRegex = Regex("""\[([^\]\n]+)\]\((https?://[^\s)]+)\)""")
    private val bareUrlCandidateRegex = Regex("""(?i)(?<![\p{L}\p{N}])https?://[^\s<>|\]\["']+""")
    private val boldRegex = Regex("""\*\*([^\s*](?:.*?[^\s*])?)\*\*""")
    private val italicAsteriskRegex = Regex("""(?<!\*)\*([^\s*](?:[^*\n]*?[^\s*])?)\*(?!\*)""")
    private val italicUnderscoreRegex = Regex("""(?<![\w])_([^\s_](?:[^_\n]*?[^\s_])?)_(?![\w])""")

    /**
     * Trims trailing Markdown/prose punctuation and unmatched closing parentheses from
     * a bare URL match so inputs like `**https://example.net**` or `(https://example.com).`
     * preserve surrounding formatting and punctuation instead of swallowing them.
     */
    internal fun trimTrailingUrlPunctuation(candidate: String): String {
        var end = candidate.length
        while (end > 0) {
            val ch = candidate[end - 1]
            when {
                ch == '*' || ch == '_' || ch == '`' || ch == '.' || ch == ',' || ch == ';' || ch == ':' || ch == '!' || ch == '?' -> end--
                ch == ')' -> {
                    val slice = candidate.substring(0, end)
                    if (slice.count { it == ')' } > slice.count { it == '(' }) end-- else break
                }
                else -> break
            }
        }
        return candidate.substring(0, end)
    }

    /**
     * Converts basic Markdown formatting (`**bold**`, `*italic*`, `_italic_`,
     * `` `code` ``, `[label](url)` links, and fenced code blocks) in already-HTML-escaped
     * plain text into Sharkord-compatible HTML tags while leaving URLs and code contents untouched.
     * Note: `~~strike~~` is intentionally left as-is because Sharkord server strips `<s>`.
     */
    fun markdownToHtml(escapedText: String): String {
        if (escapedText.isEmpty()) return escapedText

        val normalized = escapedText.replace("\r\n", "\n").replace('\r', '\n')
        val placeholders = mutableListOf<String>()
        fun stash(html: String): String {
            val token = "\uE000MD${placeholders.size}\uE001"
            placeholders.add(html)
            return token
        }

        var text = fencedCodeRegex.replace(normalized) { m ->
            stash("<pre><code>${m.groupValues[1].trim('\r', '\n')}</code></pre>")
        }
        text = inlineCodeRegex.replace(text) { m ->
            stash("<code>${m.groupValues[1]}</code>")
        }
        text = markdownLinkRegex.replace(text) { m ->
            val label = m.groupValues[1]
            val url = m.groupValues[2]
            stash("""<a target="_blank" rel="noopener noreferrer nofollow" href="$url">$label</a>""")
        }
        text = bareUrlCandidateRegex.replace(text) { m ->
            val url = trimTrailingUrlPunctuation(m.value)
            val suffix = m.value.substring(url.length)
            stash(url) + suffix
        }

        text = boldRegex.replace(text) { m -> "<strong>${m.groupValues[1]}</strong>" }
        text = italicAsteriskRegex.replace(text) { m -> "<em>${m.groupValues[1]}</em>" }
        text = italicUnderscoreRegex.replace(text) { m -> "<em>${m.groupValues[1]}</em>" }

        for (i in placeholders.indices) {
            text = text.replace("\uE000MD$i\uE001", placeholders[i])
        }
        return text
    }

    private val protectedHtmlBlockRegex = Regex(
        """<pre\b[^>]*>[\s\S]*?</pre>|<code\b[^>]*>[\s\S]*?</code>|<a\b[^>]*>[\s\S]*?</a>""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Applies [transform] only to segments of [html] outside `<pre>`, `<code>`, and `<a>` blocks.
     */
    fun transformOutsideCodeAndLinks(html: String, transform: (String) -> String): String {
        if (html.isEmpty() || !html.contains('<')) return transform(html)
        val out = StringBuilder(html.length)
        var lastIndex = 0
        for (match in protectedHtmlBlockRegex.findAll(html)) {
            if (match.range.first > lastIndex) {
                out.append(transform(html.substring(lastIndex, match.range.first)))
            }
            out.append(match.value)
            lastIndex = match.range.last + 1
        }
        if (lastIndex < html.length) {
            out.append(transform(html.substring(lastIndex)))
        }
        return out.toString()
    }

    /**
     * Auto-links raw URLs while skipping `<pre>`, `<code>`, and existing `<a>` blocks
     * and trimming trailing Markdown/prose punctuation so links like
     * `<strong>https://example.net</strong>` and `[[LINK|https://example.com|fake]]`
     * are linked cleanly.
     */
    fun autoLinkOutsideCode(html: String, urlRegex: Regex = bareUrlCandidateRegex): String {
        if (html.isEmpty() || !html.contains("http", ignoreCase = true)) return html
        return transformOutsideCodeAndLinks(html) { segment ->
            urlRegex.replace(segment) { m ->
                val url = trimTrailingUrlPunctuation(m.value)
                val suffix = m.value.substring(url.length)
                """<a target="_blank" rel="noopener noreferrer nofollow" href="$url">$url</a>$suffix"""
            }
        }
    }

    /**
     * Block-level representation of parsed message content so `<pre>` code blocks
     * can render in dedicated scrollable cards while preserving blank lines around them.
     */
    sealed interface MessageBlock {
        data class RichText(val nodes: List<HtmlNode>) : MessageBlock
        data class CodeBlock(val code: String) : MessageBlock
    }

    /**
     * Splits [nodes] into alternating [MessageBlock.RichText] and [MessageBlock.CodeBlock]
     * segments. Flattens `<p>`/`<div>` containers that wrap `<pre>` blocks and removes at
     * most ONE separator line break immediately before/after a `<pre>` block so intentional
     * blank lines between code blocks and surrounding text are preserved.
     */
    fun splitMessageBlocks(nodes: List<HtmlNode>): List<MessageBlock> {
        if (!containsPreElement(nodes)) {
            return if (nodes.isEmpty()) emptyList() else listOf(MessageBlock.RichText(nodes))
        }

        val blocks = mutableListOf<MessageBlock>()
        val inlineBuffer = mutableListOf<HtmlNode>()

        fun flushInline(trimStart: Boolean, trimEnd: Boolean) {
            if (inlineBuffer.isEmpty()) return
            var slice: List<HtmlNode> = inlineBuffer.toList()
            inlineBuffer.clear()
            if (trimStart) slice = dropOneLeadingBreak(slice)
            if (trimEnd) slice = dropOneTrailingBreak(slice)
            val hasVisible = slice.any { node ->
                when (node) {
                    is HtmlNode.Text -> node.value.isNotBlank()
                    is HtmlNode.Element -> true
                }
            }
            if (hasVisible) {
                blocks.add(MessageBlock.RichText(slice))
            }
        }

        fun walk(list: List<HtmlNode>) {
            for (node in list) {
                when {
                    node is HtmlNode.Element && node.tag == "pre" -> {
                        flushInline(trimStart = blocks.isNotEmpty(), trimEnd = true)
                        val code = buildString { collectCodePlainText(node.children, this) }.trim('\r', '\n')
                        blocks.add(MessageBlock.CodeBlock(code))
                    }
                    node is HtmlNode.Element && (node.tag == "p" || node.tag == "div") && containsPreElement(node.children) -> {
                        walk(node.children)
                        if (inlineBuffer.isNotEmpty()) {
                            flushInline(trimStart = blocks.isNotEmpty(), trimEnd = true)
                        }
                    }
                    else -> inlineBuffer.add(node)
                }
            }
        }

        walk(nodes)
        flushInline(trimStart = blocks.isNotEmpty(), trimEnd = false)
        return blocks
    }

    private fun containsPreElement(nodes: List<HtmlNode>): Boolean {
        for (node in nodes) {
            if (node is HtmlNode.Element) {
                if (node.tag == "pre") return true
                if (containsPreElement(node.children)) return true
            }
        }
        return false
    }

    private fun collectCodePlainText(nodes: List<HtmlNode>, out: StringBuilder) {
        for (node in nodes) {
            when (node) {
                is HtmlNode.Text -> out.append(node.value.replace("\r\n", "\n").replace('\r', '\n'))
                is HtmlNode.Element -> when (node.tag) {
                    "br" -> out.append('\n')
                    else -> collectCodePlainText(node.children, out)
                }
            }
        }
    }

    private fun dropOneLeadingBreak(nodes: List<HtmlNode>): List<HtmlNode> {
        if (nodes.isEmpty()) return nodes
        val first = nodes.first()
        return when {
            first is HtmlNode.Element && first.tag == "br" -> nodes.drop(1)
            first is HtmlNode.Text && first.value.startsWith('\n') -> {
                val rest = first.value.substring(1)
                if (rest.isEmpty()) nodes.drop(1) else listOf(HtmlNode.Text(rest)) + nodes.drop(1)
            }
            else -> nodes
        }
    }

    private fun dropOneTrailingBreak(nodes: List<HtmlNode>): List<HtmlNode> {
        if (nodes.isEmpty()) return nodes
        val last = nodes.last()
        return when {
            last is HtmlNode.Element && last.tag == "br" -> nodes.dropLast(1)
            last is HtmlNode.Text && last.value.endsWith('\n') -> {
                val rest = last.value.dropLast(1)
                if (rest.isEmpty()) nodes.dropLast(1) else nodes.dropLast(1) + HtmlNode.Text(rest)
            }
            else -> nodes
        }
    }

    /**
     * Converts HTML message content to editable Markdown text using [MessageHtmlParser].
     * Preserves multiline code blocks, indentation, tabs, links, formatting tags as Markdown,
     * and custom emote `:shortcodes:` without collapsing whitespace or emitting `￼`.
     */
    fun toEditableText(html: String?): String {
        if (html.isNullOrBlank()) return ""
        val nodes = MessageHtmlParser.parse(html)
        return buildString {
            appendNodesAsMarkdown(nodes, this)
        }.trim('\r', '\n')
    }

    /**
     * Converts HTML message content to a single-line plain preview suitable for
     * reply bars, edit bars, pinned messages, and notifications.
     */
    fun toPlainPreview(html: String?): String {
        if (html.isNullOrBlank()) return ""
        val nodes = MessageHtmlParser.parse(html)
        val raw = buildString {
            appendNodesAsPlainText(nodes, this)
        }
        return raw.replace('\u00A0', ' ')
            .replace(collapseWhitespaceRegex, " ")
            .trim()
    }

    private val collapseWhitespaceRegex = Regex("""\s+""")

    private fun appendNodesAsMarkdown(nodes: List<HtmlNode>, out: StringBuilder) {
        nodes.forEachIndexed { index, node ->
            when (node) {
                is HtmlNode.Text -> out.append(node.value)
                is HtmlNode.Element -> {
                    when (node.tag) {
                        "br" -> out.append('\n')
                        "p", "div" -> {
                            val before = out.length
                            appendNodesAsMarkdown(node.children, out)
                            if (out.length > before && hasNonEmptyFollowingSibling(nodes, index)) {
                                if (!out.endsWith('\n')) out.append('\n')
                            }
                        }
                        "li" -> {
                            out.append("- ")
                            appendNodesAsMarkdown(node.children, out)
                            if (hasNonEmptyFollowingSibling(nodes, index) && !out.endsWith('\n')) {
                                out.append('\n')
                            }
                        }
                        "blockquote" -> {
                            val quoted = buildString { appendNodesAsMarkdown(node.children, this) }.trim('\r', '\n')
                            if (quoted.isNotEmpty()) {
                                out.append(quoted.lines().joinToString("\n") { "> $it" })
                                if (hasNonEmptyFollowingSibling(nodes, index) && !out.endsWith('\n')) {
                                    out.append('\n')
                                }
                            }
                        }
                        "pre" -> {
                            val codeContent = buildString {
                                appendCodeVerbatim(node.children, this)
                            }.trim('\r', '\n')
                            out.append("```\n").append(codeContent).append("\n```")
                        }
                        "code" -> {
                            val codeContent = buildString {
                                appendCodeVerbatim(node.children, this)
                            }
                            out.append('`').append(codeContent).append('`')
                        }
                        "strong", "b" -> {
                            out.append("**")
                            appendNodesAsMarkdown(node.children, out)
                            out.append("**")
                        }
                        "em", "i" -> {
                            out.append('*')
                            appendNodesAsMarkdown(node.children, out)
                            out.append('*')
                        }
                        "a" -> {
                            val url = node.attrs["href"]
                            val label = buildString { appendNodesAsMarkdown(node.children, this) }
                            val plainLabel = buildString { appendNodesAsPlainText(node.children, this) }.trim()
                            if (url.isNullOrEmpty()) {
                                out.append(label)
                            } else if (plainLabel.isEmpty() || plainLabel == url) {
                                out.append(url)
                            } else {
                                out.append('[').append(label).append("](").append(url).append(')')
                            }
                        }
                        "span" -> {
                            if (node.dataType == "emoji") {
                                val shortcode = resolveEmojiShortcode(node)
                                if (shortcode.isNotEmpty()) out.append(shortcode)
                            } else {
                                appendNodesAsMarkdown(node.children, out)
                            }
                        }
                        "img" -> {
                            val text = resolveImgAltText(node)
                            if (text.isNotEmpty()) out.append(text)
                        }
                        else -> appendNodesAsMarkdown(node.children, out)
                    }
                }
            }
        }
    }

    private fun appendCodeVerbatim(nodes: List<HtmlNode>, out: StringBuilder) {
        for (node in nodes) {
            when (node) {
                is HtmlNode.Text -> out.append(node.value.replace("\r\n", "\n").replace('\r', '\n'))
                is HtmlNode.Element -> when (node.tag) {
                    "br" -> out.append('\n')
                    else -> appendCodeVerbatim(node.children, out)
                }
            }
        }
    }

    private fun appendNodesAsPlainText(nodes: List<HtmlNode>, out: StringBuilder) {
        for (node in nodes) {
            when (node) {
                is HtmlNode.Text -> out.append(node.value)
                is HtmlNode.Element -> when (node.tag) {
                    "li" -> {
                        appendNodesAsPlainText(node.children, out)
                        if (out.isNotEmpty() && !out.last().isWhitespace()) out.append(' ')
                    }
                    "br", "p", "div" -> {
                        if (node.children.isNotEmpty()) {
                            appendNodesAsPlainText(node.children, out)
                        }
                        if (out.isNotEmpty() && !out.last().isWhitespace()) out.append(' ')
                    }
                    "span" -> {
                        if (node.dataType == "emoji") {
                            val shortcode = resolveEmojiShortcode(node)
                            if (shortcode.isNotEmpty()) out.append(shortcode)
                        } else {
                            appendNodesAsPlainText(node.children, out)
                        }
                    }
                    "img" -> {
                        val text = resolveImgAltText(node)
                        if (text.isNotEmpty()) out.append(text)
                    }
                    else -> appendNodesAsPlainText(node.children, out)
                }
            }
        }
    }

    private fun hasNonEmptyFollowingSibling(nodes: List<HtmlNode>, index: Int): Boolean {
        for (i in index + 1 until nodes.size) {
            when (val sibling = nodes[i]) {
                is HtmlNode.Text -> if (sibling.value.isNotEmpty()) return true
                is HtmlNode.Element -> return true
            }
        }
        return false
    }

    private fun resolveEmojiShortcode(span: HtmlNode.Element): String {
        val dataName = span.attrs["data-name"]?.trim()
        if (!dataName.isNullOrEmpty()) return ensureShortcodeColons(dataName)
        val img = span.children.filterIsInstance<HtmlNode.Element>().firstOrNull { it.tag == "img" }
        val alt = img?.attrs?.get("alt")?.trim()
        if (!alt.isNullOrEmpty()) return ensureShortcodeColons(alt)
        return ""
    }

    private fun resolveImgAltText(img: HtmlNode.Element): String {
        val alt = img.attrs["alt"]?.trim().orEmpty()
        if (alt.isEmpty()) return ""
        val clazz = img.attrs["class"].orEmpty()
        return if (clazz.contains("emoji", ignoreCase = true)) {
            ensureShortcodeColons(alt)
        } else {
            alt
        }
    }

    private fun ensureShortcodeColons(raw: String): String {
        val cleaned = raw.trim().removeSurrounding(":")
        return if (cleaned.isEmpty()) "" else ":$cleaned:"
    }
}
