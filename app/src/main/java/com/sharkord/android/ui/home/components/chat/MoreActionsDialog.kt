package com.sharkord.android.ui.home.components.chat

import android.content.*
import android.os.*
import android.util.*
import android.widget.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import com.sharkord.android.R
import com.sharkord.android.data.model.Message
import com.sharkord.android.ui.theme.*
import com.sharkord.android.utils.*
import kotlinx.coroutines.*
import kotlin.Pair

/*
 Detailed actions for a message.

 Keep actions start-aligned so the menu can accommodate headings,
 dividers, and expandable groups in the future.

 Consider moving less frequently used actions (Edit, Delete, Pin)
 and moderator-only actions here to free up space on the icon bar
 for common actions such as Copy message.
*/

/**
 * A single row in [MoreActionsDialog].
 *
 * The first component is a stable key unique within the list. The second renders
 * the row and decides when to call `dismiss` after an action.
 */
internal typealias MoreAction = Pair<String, @Composable (dismiss: () -> Unit) -> Unit>

/**
 * Builds the list of actions the user can perform on [message] from the More menu.
 *
 * If the message has non-blank text, the list includes a button that copies the
 * message to the clipboard as editable Markdown. The list is reused until the
 * message content changes.
 *
 * @return A non-empty list of rows for [MoreActionsDialog], or `null` if no actions are available.
 */
@Composable
internal fun rememberMoreActions(message: Message): List<MoreAction>? {
    return remember(message.content) {
        buildList<MoreAction> {
            fun addAction(
                key: String,
                action: @Composable (dismiss: () -> Unit) -> Unit
            ) = add(key to action)

            MessageHtmlUtils.toEditableText(message.content)
                .takeIf { it.isNotBlank() }
                ?.let { text ->
                    addAction("copyMessage") { dismiss ->
                        val context = LocalContext.current
                        val clipboard = LocalClipboard.current
                        val scope = rememberCoroutineScope()
                        MoreActionButton(
                            label = stringResource(R.string.common_copyMessage)
                        ) {
                            scope.launch {
                                copyMessage(
                                    context = context,
                                    clipboard = clipboard,
                                    label = "message",
                                    text = text
                                )
                                dismiss()
                            }
                        }
                    }
                }
        }.takeIf { it.isNotEmpty() }
    }
}

/**
 * Renders a text button that runs a message action when tapped.
 *
 * The button sits at the start of the row and wraps [label] with padding.
 * Tapping the remaining space in the row does not trigger [onClick].
 */
@Composable
private fun MoreActionButton(label: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Text(
            text = label,
            textAlign = TextAlign.Start,
            color = SharkordTheme.colors.primaryText
        )
    }
}

/**
 * Lets the user choose an additional action for the selected message or return
 * to the reaction picker without performing an action.
 *
 * The preview and Cancel button stay visible while the actions scroll.
 * The preview shows up to two lines of [message] or the attachment count
 * when the body is blank. Truncating the preview leaves the copied text intact.
 *
 * @param moreActions Rows from [rememberMoreActions]. The dialog stays hidden when this is `null`.
 * @param dismiss Passed to each row to close both the dialog and the message menu
 * after an action completes.
 * @param onDismissRequest Closes only the dialog when the user taps Cancel,
 * presses Back, or taps outside it.
 */
@Composable
internal fun MoreActionsDialog(
    message: Message,
    moreActions: List<MoreAction>?,
    dismiss: () -> Unit,
    onDismissRequest: () -> Unit
) {
    if (moreActions == null) return

    val resources = LocalResources.current
    val preview = remember(message, LocalConfiguration.current) {
        MessageHtmlUtils.toPlainPreview(message.content).ifBlank {
            val count = message.files.size
            resources.getQuantityString(
                R.plurals.chat_emptyMessageWithAttachments,
                count,
                count
            )
        }
    }
    val dividerColor = SharkordTheme.colors.foregroundText.copy(alpha = 0.12f)
    Dialog(onDismissRequest = onDismissRequest) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SharkordTheme.colors.bgColor
        ) {
            // If the menu grows large, consider LazyColumn. It doesn't support
            // Modifier.width(IntrinsicSize.Max), so revisit the dialog width then.
            Column(modifier = Modifier.width(IntrinsicSize.Max)) {
                Text(
                    text = preview,
                    modifier = Modifier
                        .widthIn(max = 280.dp)
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = SharkordTheme.colors.primaryText.copy(alpha = 0.75f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                HorizontalDivider(color = dividerColor)
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 8.dp)
                ) {
                    moreActions.forEach { (actionKey, compose) ->
                        key(actionKey) {
                            compose(dismiss)
                        }
                    }
                }
                HorizontalDivider(color = dividerColor)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismissRequest) {
                        Text(
                            text = stringResource(R.string.common_cancel),
                            color = SharkordTheme.colors.primaryText
                        )
                    }
                }
            }
        }
    }
}

/**
 * Copies the message and reports clipboard failures on all Android versions.
 * Android 13 and later provide their own confirmation on success.
 */
private suspend fun copyMessage(
    context: Context,
    clipboard: Clipboard,
    label: String,
    text: String
) {
    try {
        clipboard.setClipEntry(
            ClipEntry(
                ClipData.newPlainText(
                    /* label = */label,
                    /* text = */ text
                )
            )
        )
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            context.showToast(false, R.string.common_copied)
        }
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Log.e("MoreActionsDialog", "Failed to copy message", e)
        context.showToast(true, R.string.common_failedCopyMessage)
    }
}

/**
 * Shows the string identified by [resId] as a toast on the main thread.
 *
 * Logs and suppresses failures when displaying the toast so they don't
 * interrupt the caller's error handling.
 */
private fun Context.showToast(
    long: Boolean,
    resId: Int,
) = runOnMainLooper {
    try {
        Toast.makeText(
            this,
            resId,
            when {
                long -> Toast.LENGTH_LONG
                else -> Toast.LENGTH_SHORT
            }
        ).show()
    } catch (ex: Throwable) {
        Log.e("MoreActionsDialog", "showToast failed.", ex)
    }
}

/**
 * Runs [block] immediately when called on the main thread.
 * Otherwise, posts [block] to the main thread's message queue.
 */
private fun runOnMainLooper(block: () -> Unit) {
    Looper.getMainLooper()
        .takeIf { !it.isCurrentThread }
        ?.let { Handler(it).post { block() } }
        ?: block()
}
