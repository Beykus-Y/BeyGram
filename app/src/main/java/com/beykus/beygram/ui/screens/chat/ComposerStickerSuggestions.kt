package com.beykus.beygram.ui.screens.chat

import android.content.Context
import android.icu.lang.UCharacter
import android.icu.lang.UProperty
import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.StickerItem
import com.beykus.beygram.domain.repository.ConversationRepository
import com.beykus.beygram.ui.components.emojiClusterRanges
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlin.coroutines.coroutineContext

internal enum class StickerSuggestionMode(@StringRes val title: Int) {
    Off(R.string.sticker_suggestions_off),
    Local(R.string.sticker_suggestions_local),
    Public(R.string.sticker_suggestions_public)
}

@Composable
internal fun rememberStickerSuggestionPreference(accountId: String): Pair<StickerSuggestionMode, (StickerSuggestionMode) -> Unit> {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("composer_sticker_suggestions", Context.MODE_PRIVATE) }
    fun read(): StickerSuggestionMode =
        StickerSuggestionMode.entries.firstOrNull { it.name == prefs.getString(accountId, null) } ?: StickerSuggestionMode.Local
    var mode by remember(prefs, accountId) { mutableStateOf(read()) }
    DisposableEffect(prefs, accountId) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
            if (changed == accountId) mode = read()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return mode to { selected ->
        mode = selected
        prefs.edit().putString(accountId, selected.name).apply()
    }
}

internal fun composerStickerEmoji(text: String): String? {
    val emoji = text.trim()
    // The grapheme test also preserves flags, ZWJ sequences and tone modifiers as written.
    if (emoji.isEmpty() || emoji.length > 64) return null
    val first = emoji.codePointAt(0)
    if (!UCharacter.hasBinaryProperty(first, UProperty.EMOJI)) return null
    if (first < 128 && !emoji.endsWith('\u20E3')) return null
    if (UCharacter.hasBinaryProperty(first, UProperty.EMOJI_MODIFIER)) return null
    return emoji.takeIf { emojiClusterRanges(it).singleOrNull() == it.indices }
}

@Composable
internal fun ComposerStickerSuggestions(
    text: String,
    cursor: ComposerCursor,
    mode: StickerSuggestionMode,
    chatId: Long,
    conversation: ConversationRepository,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    onPick: (StickerItem) -> Unit
) {
    val selection = cursor.suggestionSelection(text)
    val emoji = if (mode != StickerSuggestionMode.Off && selection?.collapsed == true &&
        conversation.canSuggestStickers(chatId)
    ) composerStickerEmoji(text) else null
    var local by remember(emoji) { mutableStateOf<List<StickerItem>>(emptyList()) }
    var remote by remember(emoji, mode) { mutableStateOf<List<StickerItem>>(emptyList()) }
    val premium by remember(conversation) { conversation.observeIsPremium() }.collectAsStateWithLifecycle(initialValue = null)
    var knownPremium by remember(conversation) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(emoji, mode) {
        if (emoji == null) {
            local = emptyList()
            return@LaunchedEffect
        }
        delay(300)
        val results = conversation.suggestStickers(chatId, emoji, searchPublic = false).getOrDefault(emptyList())
        coroutineContext.ensureActive()
        local = results
        if (premium == null && knownPremium == null && results.any { it.premium }) {
            knownPremium = conversation.isPremiumAccount().getOrNull()
        }
    }
    LaunchedEffect(emoji, mode) {
        if (emoji == null || mode != StickerSuggestionMode.Public) return@LaunchedEffect
        delay(400)
        val results = conversation.suggestStickers(chatId, emoji, searchPublic = true).getOrDefault(emptyList())
        coroutineContext.ensureActive()
        remote = results
        if (premium == null && knownPremium == null && results.any { it.premium }) {
            knownPremium = conversation.isPremiumAccount().getOrNull()
        }
    }
    val canSendPremium = (premium ?: knownPremium) == true
    val stickers = (local + remote).distinctBy { it.key }.filter { canSendPremium || !it.premium }
    if (emoji == null || stickers.isEmpty()) return
    LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 10.dp)) {
        items(stickers, key = { it.key }) { sticker ->
            val label = stringResource(R.string.sticker_panel_item_description, sticker.emoji)
            Box(
                Modifier.size(56.dp).clickable(role = Role.Button) {
                    if (cursor.suggestionSelection(text)?.collapsed == true && conversation.canSuggestStickers(chatId)) {
                        onPick(sticker)
                    }
                }.semantics { contentDescription = label }
            ) {
                StickerPanelArtwork(sticker, Modifier.fillMaxSize().padding(4.dp), observeFile, downloadFile, thumbnailOnly = true)
            }
        }
    }
}
