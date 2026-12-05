package com.sharkord.android.ui.home.components.chat

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.sharkord.android.data.model.Emoji

/**
 * Shared persistence helper for recently used custom emotes and message reactions.
 * Reuses a single Gson instance and TypeToken across the app.
 */
object RecentEmojiPrefs {
    private const val PREFS_NAME = "emoji_reactions_prefs"
    private const val KEY_RECENT_REACTIONS = "recent_reactions"
    private const val KEY_RECENT_CUSTOM_EMOJIS = "recent_custom_emojis"
    private const val MAX_RECENT_REACTIONS = 15
    private const val MAX_RECENT_CUSTOM_EMOJIS = 24

    private val gson = Gson()
    private val stringListType = object : TypeToken<List<String>>() {}.type
    private val defaultReactions = listOf("👍", "❤️", "😂", "🔥", "😮")

    fun getRecentReactions(context: Context): List<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_RECENT_REACTIONS, null) ?: return defaultReactions
        return try {
            gson.fromJson<List<String>>(raw, stringListType)?.takeIf { it.isNotEmpty() } ?: defaultReactions
        } catch (_: Exception) {
            defaultReactions
        }
    }

    fun recordRecentReaction(context: Context, reaction: String) {
        val updated = getRecentReactions(context).toMutableList().apply {
            remove(reaction)
            add(0, reaction)
        }.take(MAX_RECENT_REACTIONS)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECENT_REACTIONS, gson.toJson(updated, stringListType))
            .apply()
    }

    fun getRecentCustomEmojiNames(context: Context): List<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_RECENT_CUSTOM_EMOJIS, null) ?: return emptyList()
        return try {
            gson.fromJson<List<String>>(raw, stringListType) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun recordRecentCustomEmoji(context: Context, emojiName: String): List<String> {
        val updated = getRecentCustomEmojiNames(context).toMutableList().apply {
            remove(emojiName)
            add(0, emojiName)
        }.take(MAX_RECENT_CUSTOM_EMOJIS)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECENT_CUSTOM_EMOJIS, gson.toJson(updated, stringListType))
            .apply()
        return updated
    }

    fun resolveRecentCustomEmojis(recentNames: List<String>, available: List<Emoji>): List<Emoji> {
        if (recentNames.isEmpty() || available.isEmpty()) return emptyList()
        val byName = available.associateBy { it.name }
        return recentNames.mapNotNull { byName[it] }
    }
}
