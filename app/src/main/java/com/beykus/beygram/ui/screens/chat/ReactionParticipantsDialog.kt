package com.beykus.beygram.ui.screens.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MessageReaction
import com.beykus.beygram.domain.model.ReactionOption
import com.beykus.beygram.domain.model.identity
import com.beykus.beygram.domain.model.ReactionParticipant
import com.beykus.beygram.domain.repository.ConversationRepository
import com.beykus.beygram.ui.components.BeyGramDialog
import com.beykus.beygram.ui.components.TelegramAvatar
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.text.userMessage
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlin.coroutines.coroutineContext

@Composable
internal fun ReactionParticipantsDialog(
    conversation: ConversationRepository,
    chatId: Long,
    messageId: Long,
    initialReaction: ReactionOption,
    reactions: List<MessageReaction>,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    onOpenProfile: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val palette = beyGramPalette()
    val filters = remember(reactions) { reactions.filter { !it.isPaid } }
    var selected by remember(conversation, chatId, messageId, initialReaction) { mutableStateOf<ReactionOption?>(initialReaction) }
    val filter = selected?.identity()?.let { identity -> filters.firstOrNull { it.option.identity() == identity }?.option }
    val counts = remember(filters, filter) { filters.filter { filter == null || it.option == filter }.map { it.option to it.count } }
    BeyGramDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.chat_reaction_participants),
        content = {
            Column {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item(key = "all") {
                        FilterChip(
                            selected = filter == null,
                            onClick = { selected = null },
                            label = { Text(stringResource(R.string.chats_filter_all)) }
                        )
                    }
                    items(filters, key = { "${it.customEmojiId}:${it.emoji}" }) { reaction ->
                        val label = if (reaction.customEmojiId == 0L) {
                            stringResource(R.string.chat_reaction_description, reaction.emoji, reaction.count)
                        } else stringResource(R.string.chat_reaction_custom_description, reaction.count)
                        FilterChip(
                            selected = filter == reaction.option,
                            onClick = { selected = reaction.option },
                            modifier = Modifier.semantics { contentDescription = label },
                            leadingIcon = {
                                ReactionGlyph(reaction.option, 16.dp, 16.sp, conversation::observeCustomEmoji, observeFile, downloadFile, animated = false)
                            },
                            label = { Text(reaction.count.toString()) }
                        )
                    }
                }
                key(conversation, chatId, messageId, filter, counts) {
                    var people by remember { mutableStateOf<List<ReactionParticipant>>(emptyList()) }
                    var nextOffset by remember { mutableStateOf("") }
                    var request by remember { mutableIntStateOf(0) }
                    var loading by remember { mutableStateOf(true) }
                    var error by remember { mutableStateOf<String?>(null) }
                    LaunchedEffect(request) {
                        loading = true
                        error = null
                        val offset = nextOffset
                        val result = conversation.reactionParticipants(chatId, messageId, filter, offset)
                        coroutineContext.ensureActive()
                        result.onSuccess { page ->
                            if (page == null) {
                                people = emptyList()
                                nextOffset = ""
                            } else {
                                people = (people + page.people).distinctBy { it.key to it.option }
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
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
                        items(people, key = { "${it.key}:${it.option?.customEmojiId}:${it.option?.emoji}" }) { participant ->
                            val name = participant.name.ifBlank { stringResource(R.string.chat_poll_voter_unknown) }
                            Row(
                                Modifier.fillMaxWidth()
                                    .then(participant.accessibleUserId?.let { id ->
                                        Modifier.clickable(role = Role.Button) { onDismiss(); onOpenProfile(id) }
                                    } ?: Modifier)
                                    .heightIn(min = 48.dp).padding(vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TelegramAvatar(name.take(1), palette.accentSoft, 32.dp, participant.photo, observeFile, downloadFile)
                                Text(name, Modifier.weight(1f))
                                if (filter == null) participant.option?.let {
                                    ReactionGlyph(it, 18.dp, 18.sp, conversation::observeCustomEmoji, observeFile, downloadFile, animated = false)
                                }
                            }
                        }
                        item {
                            when {
                                loading -> Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(Modifier.size(22.dp))
                                }
                                error != null -> Column {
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
                }
            }
        },
        confirmText = stringResource(R.string.common_close),
        onConfirm = onDismiss,
        scrollableContent = false
    )
}
