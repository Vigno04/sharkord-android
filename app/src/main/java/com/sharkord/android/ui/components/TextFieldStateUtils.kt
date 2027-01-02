package com.sharkord.android.ui.components

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd

/**
 * Starts a new editing session with the cursor at the end of [text].
 * Programmatic edits are undoable too. Discard the previous password or message history.
 *
 * @param text Initial value for the new session, or an empty string to clear the field.
 */
internal fun TextFieldState.resetText(text: String = "") {
    setTextAndPlaceCursorAtEnd(text)
    undoState.clearHistory()
}
