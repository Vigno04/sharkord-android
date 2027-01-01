package com.sharkord.android.ui.home.components

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import com.sharkord.android.data.model.User
import com.sharkord.android.ui.components.resetText
import com.sharkord.android.ui.home.ChatUiState
import com.sharkord.android.ui.home.components.chat.ChatInputBar
import com.sharkord.android.ui.home.components.chat.insertChatText
import com.sharkord.android.ui.theme.SharkordTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

class ChatInputBarTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun completingMentionPreservesFollowingTextAndCursor() {
        val draft = TextFieldState()
        rule.setContent {
            SharkordTheme {
                ChatInputBar(
                    channelName = "test",
                    users = listOf(User(1, "Alice")),
                    uiState = ChatUiState(),
                    inputText = draft,
                    onSend = {},
                    onCancelReply = {},
                    onCancelEdit = {},
                    onFileUpload = { _, _ -> },
                    onRemoveAttachment = {},
                    onSendAudioRecording = { _, _ -> }
                )
            }
        }
        val field = rule.onNode(hasSetTextAction())
        field.performTextInput("Hi @alworld")
        field.performTextInputSelection(TextRange("Hi @al".length))
        rule.onNodeWithText("Alice").performClick()
        field.performTextInput("dear ")
        rule.runOnIdle {
            assertEquals("Hi @Alice dear world", draft.text.toString())
            assertEquals(TextRange("Hi @Alice dear ".length), draft.selection)
        }
    }

    @Test
    fun startingNewDraftClearsUndoHistory() {
        val draft = TextFieldState()
        draft.insertChatText("first message")
        draft.resetText()
        assertFalse(draft.undoState.canUndo)
        draft.resetText("editing another message")
        assertFalse(draft.undoState.canUndo)
        assertEquals(TextRange(draft.text.length), draft.selection)
    }

    @Test
    fun pickerReplacesReversedSelectionAndMovesCursorAfterEmoji() {
        val draft = TextFieldState("aBCd", TextRange(3, 1))
        draft.insertChatText("😀")
        assertEquals("a😀d", draft.text.toString())
        assertEquals(TextRange("a😀".length), draft.selection)
    }
}
