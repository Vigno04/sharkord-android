package com.sharkord.android.ui.home.components

import android.content.Context
import android.util.Log
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.sharkord.android.R
import com.sharkord.android.SharkordApplication

data class StandardEmojiSuggestion(
    val shortcode: String,
    val emoji: String
)

object EmojiMapper {
    private const val TAG = "EmojiMapper"

    private val shortcodeTokenRegex = Regex(""":([a-zA-Z0-9_+-]+):""")
    private val htmlTagOrUrlRegex = Regex(
        """<pre\b[^>]*>[\s\S]*?</pre>|<code\b[^>]*>[\s\S]*?</code>|<[^>]+>|https?://\S+""",
        RegexOption.IGNORE_CASE
    )

    @Volatile
    private var emojiMap: Map<String, String>? = null

    @Volatile
    private var lowercaseMap: Map<String, String>? = null

    @Volatile
    private var searchEntries: List<Pair<String, StandardEmojiSuggestion>> = emptyList()

    private fun ensureLoaded(): Map<String, String> {
        emojiMap?.let { return it }
        synchronized(this) {
            emojiMap?.let { return it }
            val loaded = try {
                val context: Context = SharkordApplication.instance
                context.resources.openRawResource(R.raw.emoji_shortcodes)
                    .bufferedReader()
                    .use { reader ->
                        val type = object : TypeToken<Map<String, String>>() {}.type
                        Gson().fromJson<Map<String, String>>(reader, type) ?: emptyMap()
                    }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load emoji shortcodes", e)
                emptyMap()
            }
            setEntries(loaded)
            return loaded
        }
    }

    internal fun setEntries(entries: Map<String, String>) {
        emojiMap = entries
        lowercaseMap = entries.entries.associate { (k, v) -> k.lowercase() to v }
        searchEntries = entries.entries.map { (k, v) -> k.lowercase() to StandardEmojiSuggestion(k, v) }
    }

    /**
     * Resolves an emoji shortcode (like "grinning_face_with_closed_eyes" or ":smile:")
     * to its Unicode emoji character. Returns the input unchanged if it is already a
     * Unicode emoji or not found in the table.
     */
    fun map(code: String): String {
        val map = ensureLoaded()
        val trimmed = code.trim().removeSurrounding(":")
        return map[trimmed]
            ?: map[code]
            ?: lowercaseMap?.get(trimmed.lowercase())
            ?: code
    }

    /**
     * Returns the Unicode emoji for a shortcode, or null if not found.
     */
    fun mapOrNull(shortcode: String): String? {
        val map = ensureLoaded()
        val trimmed = shortcode.trim().removeSurrounding(":")
        return map[trimmed] ?: lowercaseMap?.get(trimmed.lowercase())
    }

    /**
     * Exposes the entire database of shortcode-to-unicode emoji mappings.
     */
    fun getAllEmojis(): Map<String, String> = ensureLoaded()

    /**
     * Searches standard emojis by shortcode for autocomplete.
     * Ranks exact/prefix matches above substring matches and deduplicates by Unicode emoji.
     */
    fun search(query: String, limit: Int = 12): List<StandardEmojiSuggestion> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()

        ensureLoaded()
        val entries = searchEntries
        val prefixMatches = ArrayList<StandardEmojiSuggestion>()
        val containsMatches = ArrayList<StandardEmojiSuggestion>()

        for ((lower, suggestion) in entries) {
            if (lower.startsWith(q)) {
                prefixMatches.add(suggestion)
            } else if (lower.contains(q)) {
                containsMatches.add(suggestion)
            }
        }

        prefixMatches.sortBy { it.shortcode.length }
        containsMatches.sortBy { it.shortcode.length }

        val seenEmojis = HashSet<String>(limit)
        val results = ArrayList<StandardEmojiSuggestion>(limit)
        for (item in prefixMatches) {
            if (seenEmojis.add(item.emoji)) {
                results.add(item)
                if (results.size >= limit) return results
            }
        }
        for (item in containsMatches) {
            if (seenEmojis.add(item.emoji)) {
                results.add(item)
                if (results.size >= limit) return results
            }
        }
        return results
    }

    /**
     * Replaces `:shortcode:` tokens in [text] outside HTML tags and URLs in a single pass.
     * [customResolver] is checked first (e.g. for server custom emotes); if it returns null,
     * falls back to standard Unicode emojis (unless the name is in [excludeNames]).
     */
    fun replaceShortcodes(
        text: String,
        excludeNames: Set<String> = emptySet(),
        customResolver: ((String) -> String?)? = null
    ): String {
        if (!text.contains(':')) return text
        ensureLoaded()

        val protectedRanges = htmlTagOrUrlRegex.findAll(text).map { it.range }.toList()
        return shortcodeTokenRegex.replace(text) { match ->
            val inProtected = protectedRanges.any { match.range.first >= it.first && match.range.last <= it.last }
            if (inProtected) return@replace match.value

            val name = match.groupValues[1]
            val customReplacement = customResolver?.invoke(name)
            if (customReplacement != null) return@replace customReplacement
            if (name in excludeNames) return@replace match.value

            mapOrNull(name) ?: match.value
        }
    }

    /**
     * Replaces standard `:shortcode:` tokens in [text] with their Unicode emoji characters,
     * skipping any names in [excludeNames] (e.g. custom server emotes) as well as HTML tags and URLs.
     */
    fun replaceStandardShortcodes(text: String, excludeNames: Set<String> = emptySet()): String {
        return replaceShortcodes(text, excludeNames = excludeNames, customResolver = null)
    }

    /**
     * Checks if the given text consists entirely of emojis and whitespace.
     */
    fun isEmojiOnly(text: String): Boolean {
        if (text.isBlank()) return false

        var emojiCount = 0
        var i = 0
        while (i < text.length) {
            val codePoint = text.codePointAt(i)
            val charCount = Character.charCount(codePoint)

            if (Character.isWhitespace(codePoint)) {
                i += charCount
                continue
            }

            if (isEmojiCodePoint(codePoint) || isEmojiModifierOrSupport(codePoint)) {
                emojiCount++
                i += charCount
                continue
            }

            // if it's a digit or keycap base character, check if followed by variation/keycap modifier
            if (codePoint == 0x23 || codePoint == 0x2A || (codePoint in 0x30..0x39)) {
                if (i + charCount < text.length) {
                    val nextCp = text.codePointAt(i + charCount)
                    val nextCharCount = Character.charCount(nextCp)
                    if (nextCp == 0xFE0F) {
                        if (i + charCount + nextCharCount < text.length) {
                            val nextNextCp = text.codePointAt(i + charCount + nextCharCount)
                            if (nextNextCp == 0x20E3) {
                                emojiCount++
                                i += charCount + nextCharCount + Character.charCount(nextNextCp)
                                continue
                            }
                        }
                    } else if (nextCp == 0x20E3) {
                        emojiCount++
                        i += charCount + nextCharCount
                        continue
                    }
                }
                return false
            }

            return false
        }

        return emojiCount > 0
    }

    private fun isEmojiCodePoint(cp: Int): Boolean {
        return (cp in 0x1F600..0x1F64F) || // Emoticons
            (cp in 0x1F300..0x1F5FF) || // Misc Symbols and Pictographs
            (cp in 0x1F900..0x1F9FF) || // Supplemental Symbols and Pictographs
            (cp in 0x1FA70..0x1FAFF) || // Symbols and Pictographs Extended-A
            (cp in 0x2600..0x26FF) || // Misc Symbols
            (cp in 0x2700..0x27BF) || // Dingbats
            (cp in 0x1F680..0x1F6FF) || // Transport and Map
            (cp in 0x1F1E6..0x1F1FF) || // Regional Indicator Symbols
            (cp in 0x1F170..0x1F19A) || // Enclosed Alphanumeric Supplement
            (cp in 0x1F200..0x1F2FF) || // Enclosed Ideographic Supplement
            (cp in 0x2190..0x21FF) || // Arrows
            (cp in 0x2300..0x23FF) || // Misc Technical
            (cp in 0x2934..0x2B55) // Misc Arrows and Shapes
    }

    private fun isEmojiModifierOrSupport(cp: Int): Boolean {
        return cp == 0x200D || // Zero Width Joiner
            (cp in 0xFE00..0xFE0F) || // Variation Selectors
            cp == 0x20E3 || // Combining Enclosing Keycap
            (cp in 0x1F3FB..0x1F3FF) // Emoji Modifier Fitzpatricks (skin tones)
    }
}
