package com.sharkord.android.ui.home.components

// Capture this before LazyColumn measures the incoming message. During a burst the
// previous animation may still be crossing a message taller than the viewport.
internal fun shouldFollowChatEnd(
    canScrollForward: Boolean,
    followingEnd: Boolean,
    scrollingBack: Boolean
): Boolean = !scrollingBack && (!canScrollForward || followingEnd)

// Only compare rows present in both layouts. A newly visible row during a
// scroll, a history prepend or a keyboard resize is not preview growth.
internal data class ChatEndLayout(
    val itemCount: Int,
    val viewportWidth: Int,
    val viewportHeight: Int,
    val rowHeights: Map<Any, Int>
) {
    fun grewSince(previous: ChatEndLayout): Boolean =
        itemCount == previous.itemCount &&
            viewportWidth == previous.viewportWidth &&
            viewportHeight == previous.viewportHeight &&
            rowHeights.any { (key, height) ->
                val oldHeight = previous.rowHeights[key]
                oldHeight != null && height > oldHeight
            }
}

// Count messages appended after previousLastId. If previousLastId was removed
// in the same update, fall back to IDs greater than it so deletions add zero
// while simultaneous new arrivals are still counted.
internal fun countNewMessages(messageIds: List<Int>, previousLastId: Int): Int {
    val previousIndex = messageIds.indexOfLast { it == previousLastId }
    if (previousIndex >= 0) return messageIds.lastIndex - previousIndex
    return messageIds.count { it > previousLastId }
}
