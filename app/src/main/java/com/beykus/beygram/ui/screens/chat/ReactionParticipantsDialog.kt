package com.beykus.beygram.ui.screens.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.beykus.beygram.domain.model.ReactionOption
import com.beykus.beygram.domain.model.ReactionParticipant
import com.beykus.beygram.domain.repository.ConversationRepository
import com.beykus.beygram.ui.components.BeyGramDialog
import com.beykus.beygram.ui.text.userMessage
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

@Composable
internal fun ReactionParticipantsDialog(
    conversation: ConversationRepository,
    chatId: Long,
    messageId: Long,
    reaction: ReactionOption,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var people by remember(conversation, chatId, messageId, reaction) { mutableStateOf<List<ReactionParticipant>>(emptyList()) }
    var nextOffset by remember(conversation, chatId, messageId, reaction) { mutableStateOf("") }
    var request by remember(conversation, chatId, messageId, reaction) { mutableIntStateOf(0) }
    var loading by remember(conversation, chatId, messageId, reaction) { mutableStateOf(true) }
    var error by remember(conversation, chatId, messageId, reaction) { mutableStateOf<String?>(null) }
    LaunchedEffect(conversation, chatId, messageId, reaction, request) {
        loading = true
        error = null
        val offset = nextOffset
        val result = conversation.reactionParticipants(chatId, messageId, reaction, offset)
        coroutineContext.ensureActive()
        result.onSuccess { page ->
            if (page == null) {
                people = emptyList()
                nextOffset = ""
            } else {
                people = (people + page.people).distinctBy { it.key }
                nextOffset = page.nextOffset.takeUnless { it == offset }.orEmpty()
            }
        }.onFailure {
            // Access may have changed since the previous page. Discard its identities before offering a retry.
            people = emptyList()
            nextOffset = ""
            error = it.userMessage(context, R.string.chat_reaction_participants_unavailable)
        }
        loading = false
    }
    BeyGramDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.chat_reaction_participants),
        content = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
                items(people, key = { it.key }) { participant ->
                    Text(
                        participant.name.ifBlank { stringResource(R.string.chat_poll_voter_unknown) },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)
                    )
                }
                item {
                    when {
                        loading -> Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                        error != null -> {
                            Text(error.orEmpty())
                            TextButton(onClick = { loading = true; request++ }) { Text(stringResource(R.string.common_retry)) }
                        }
                        nextOffset.isNotBlank() -> TextButton(onClick = { loading = true; request++ }) {
                            Text(stringResource(R.string.chat_inline_load_more))
                        }
                        people.isEmpty() -> Text(stringResource(R.string.chat_reaction_participants_unavailable))
                    }
                }
            }
        },
        confirmText = stringResource(R.string.common_close),
        onConfirm = onDismiss,
        scrollableContent = false
    )
}
