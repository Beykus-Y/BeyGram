package com.beykus.beygram.ui.screens.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.QuickReactionSettings
import com.beykus.beygram.domain.model.ReactionOption
import com.beykus.beygram.domain.model.identity
import com.beykus.beygram.domain.repository.ConversationRepository
import com.beykus.beygram.ui.components.SystemEmojiFont
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.components.emojiPresentation
import com.beykus.beygram.ui.text.userMessage
import kotlinx.coroutines.launch

@Composable
internal fun QuickReactionSetting(conversation: ConversationRepository, enabled: Boolean) {
    val settings by remember(conversation) { conversation.observeQuickReactionSettings() }
        .collectAsStateWithLifecycle(initialValue = QuickReactionSettings())
    if (settings.availableUnicode.isEmpty()) return
    val palette = beyGramPalette()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var expanded by remember(conversation) { mutableStateOf(false) }
    var pending by remember(conversation) { mutableStateOf(false) }
    var error by remember(conversation) { mutableStateOf<String?>(null) }
    TextButton(onClick = { expanded = !expanded }, enabled = enabled && !pending) {
        Text(stringResource(R.string.chat_quick_reaction_title))
    }
    if (expanded) {
        Text(stringResource(R.string.chat_quick_reaction_scope), color = palette.textSecondary, fontSize = 12.sp)
        val current = settings.preferred ?: ReactionOption("❤️")
        LazyRow(Modifier.fillMaxWidth()) {
            items(settings.availableUnicode, key = { it }) { emoji ->
                val selected = current.identity() == ReactionOption(emoji).identity()
                val label = stringResource(R.string.chat_quick_reaction_choose, emoji)
                Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .background(if (selected) palette.accentSoft else Color.Transparent)
                        .semantics { contentDescription = label }
                        .selectable(selected, enabled = enabled && !pending, role = Role.RadioButton) {
                            if (!selected && !pending) {
                                pending = true
                                error = null
                                scope.launch {
                                    try {
                                        conversation.setDefaultReaction(ReactionOption(emoji)).onFailure {
                                            error = it.userMessage(context, R.string.chat_settings_save_failed)
                                        }
                                    } finally {
                                        pending = false
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(emojiPresentation(emoji), fontSize = 24.sp, fontFamily = SystemEmojiFont)
                }
            }
        }
        error?.let { Text(it, color = palette.danger, fontSize = 13.sp) }
        HorizontalDivider(color = palette.divider, modifier = Modifier.padding(vertical = 8.dp))
    }
}
