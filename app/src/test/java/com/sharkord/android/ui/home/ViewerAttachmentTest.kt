package com.sharkord.android.ui.home

import com.sharkord.android.data.model.FileInfo
import com.sharkord.android.data.model.Message
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ViewerAttachmentTest {
    @Test
    fun browseInChatOrderAcrossMessagesWithoutWrappingOrConfusingReusedFiles() {
        val image = FileInfo("image", "a.png", "a.png")
        val video = FileInfo("video", "b", mimeType = "video/mp4")
        val audio = FileInfo("audio", "c", mimeType = "audio/mpeg")
        val pending = FileInfo("pending", mimeType = "image/png")
        fun row(id: Int, vararg files: FileInfo) = Message(id, "", 1, 1, 0L, files = files.toList())
        val messages = listOf(row(9, image, audio, video), row(12), row(14, pending, image))
        val first = ViewerAttachment(9, image)
        val second = ViewerAttachment(9, video)
        val last = ViewerAttachment(14, image)
        assertNull(messages.adjacentAttachment(first, next = false))
        assertEquals(second, messages.adjacentAttachment(first, next = true))
        assertEquals(last, messages.adjacentAttachment(second, next = true))
        assertEquals(second, messages.adjacentAttachment(last, next = false))
        assertNull(messages.adjacentAttachment(last, next = true))
        assertNull(messages.adjacentAttachment(ViewerAttachment(13, image), next = false))
    }
}
