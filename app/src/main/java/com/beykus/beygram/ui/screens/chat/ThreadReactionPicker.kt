package com.beykus.beygram.ui.screens.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MessageReactionOptions
import com.beykus.beygram.domain.model.ReactionOption
import com.beykus.beygram.domain.repository.ConversationRepository
import com.beykus.beygram.ui.components.BeyGramDialog
import com.beykus.beygram.ui.components.TextButton
import com.beykus.beygram.ui.text.userMessage
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlin.coroutines.coroutineContext

@Composable
internal fun ThreadReactionPicker(
    conversation: ConversationRepository,
    chatId: Long,
    message: ChatMessage,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    onPick: (ReactionOption) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var attempt by remember(conversation, chatId, message.id) { mutableIntStateOf(0) }
    var query by remember(conversation, chatId, message.id) { mutableStateOf("") }
    var options by remember(conversation, chatId, message.id, attempt) {
        mutableStateOf<Result<MessageReactionOptions>?>(null)
    }
    LaunchedEffect(conversation, chatId, message.id, attempt) {
        val result = conversation.messageReactionOptions(chatId, message.id)
        coroutineContext.ensureActive()
        options = result
    }
    val chosen = remember(message.reactions) {
        message.reactions.filter { it.isChosen && !it.isPaid }.mapTo(hashSetOf()) { it.option }
    }
    BeyGramDialog(
        title = stringResource(R.string.message_action_react),
        onDismissRequest = { if (query.isEmpty()) onDismiss() else query = "" },
        confirmText = stringResource(R.string.common_close),
        onConfirm = onDismiss,
        content = {
            val result = options
            when {
                result == null -> Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                result.isFailure -> Column {
                    Text(result.exceptionOrNull()?.userMessage(context, R.string.chat_reaction_failed).orEmpty())
                    TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.common_retry)) }
                }
                !result.getOrThrow().hasPickerContent -> PanelEmpty(stringResource(R.string.sticker_panel_empty_search))
                else -> MessageReactionCatalog(
                    result.getOrThrow().options, chosen, query, { query = it }, conversation,
                    conversation::observeCustomEmoji, observeFile, downloadFile, onPick,
                    customAccess = result.getOrThrow().customEmojiAccess
                )
            }
        },
        scrollableContent = false
    )
}
