package com.sharkord.android.ui.home

import com.sharkord.android.data.model.FileInfo
import com.sharkord.android.data.model.Message

/** Identifies a file within a post so reused files can have distinct transition targets. */
data class ViewerAttachment(val messageId: Int, val file: FileInfo)

/**
 * Searches loaded messages in chat order, skipping unavailable files and nonvisual attachments.
 *
 * @param current Starting attachment, identified by message and file ID.
 * @param next True for the following attachment, false for the preceding one.
 * @return The adjacent image or video, or null at either boundary or if [current] is absent.
 */
internal fun List<Message>.adjacentAttachment(current: ViewerAttachment, next: Boolean): ViewerAttachment? {
    var previous: ViewerAttachment? = null
    var found = false
    for (message in this) {
        for (file in message.files) {
            if (file.name == null || !(file.isImage || file.isVideo)) continue
            val attachment = ViewerAttachment(message.id, file)
            if (found) return attachment
            if (message.id == current.messageId && file.id == current.file.id) {
                if (!next) return previous
                found = true
            }
            previous = attachment
        }
    }
    return null
}
