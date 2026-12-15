package com.beykus.beygram.ui.screens.chat

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.PickerEmojiCategory
import com.beykus.beygram.domain.model.StickerItem
import com.beykus.beygram.domain.repository.ConversationRepository
import com.beykus.beygram.ui.components.SystemEmojiFont
import com.beykus.beygram.ui.text.userMessage
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlin.coroutines.coroutineContext

@Composable
internal fun EmojiCategoryStrip(
    categories: List<PickerEmojiCategory>,
    conversation: ConversationRepository,
    selected: PickerEmojiCategory?,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    onSelect: (PickerEmojiCategory) -> Unit
) {
    if (categories.isEmpty()) return
    LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 8.dp)) {
        items(categories) { category ->
            FilterChip(
                selected = category == selected,
                onClick = { onSelect(category) },
                label = { Text(category.title) },
                leadingIcon = {
                    val id = category.iconCustomEmojiId
                    val emoji = if (id == null) null else {
                        val observed by remember(conversation, id) { conversation.observeCustomEmoji(id) }.collectAsStateWithLifecycle()
                        observed
                    }
                    val fallback = category.iconEmoji.ifBlank { category.emojis.first() }
                    if (emoji == null) Text(fallback, fontFamily = SystemEmojiFont)
                    else CustomEmojiImage(emoji, 18.dp, observeFile, downloadFile, animated = false) {
                        Text(fallback, fontFamily = SystemEmojiFont)
                    }
                }
            )
        }
    }
}

@Composable
internal fun StickerEmojiCategoryResults(
    conversation: ConversationRepository,
    category: PickerEmojiCategory,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    onSend: (StickerItem) -> Unit,
    onOptions: (StickerItem) -> Unit
) {
    val context = LocalContext.current
    var state by remember(conversation, category) { mutableStateOf<PickerLoad<List<StickerItem>>>(PickerLoad.Loading) }
    var attempt by remember(conversation, category) { mutableIntStateOf(0) }
    LaunchedEffect(conversation, category, attempt) {
        state = PickerLoad.Loading
        val result = conversation.stickersForEmojiCategory(category.emojis)
        coroutineContext.ensureActive()
        state = result.fold(
            onSuccess = { PickerLoad.Ready(it) },
            onFailure = { PickerLoad.Failed(it.userMessage(context, R.string.sticker_panel_load_failed)) }
        )
    }
    PickerLoadContent(state, { attempt++ }) { stickers ->
        if (stickers.isEmpty()) PanelEmpty(stringResource(R.string.sticker_panel_empty_search))
        else StickerGrid(stickers, observeFile, downloadFile, onSend, onOptions)
    }
}
