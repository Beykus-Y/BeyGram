package com.beykus.beygram.ui.screens.chat

import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MessageTextEntity
import com.beykus.beygram.domain.model.TextStyleKind
import com.beykus.beygram.domain.model.parseInlineQuery
import com.beykus.beygram.domain.repository.ConversationRepository
import com.beykus.beygram.ui.components.SystemEmojiFont
import com.beykus.beygram.ui.components.emojiPresentation
import com.beykus.beygram.ui.components.beyGramPalette
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlin.coroutines.coroutineContext

private val suggestionWord = Regex("""\p{L}[\p{L}\p{M}]{1,39}""")
private val excludedEntities = setOf(
    TextStyleKind.CustomEmoji, TextStyleKind.Code, TextStyleKind.Pre, TextStyleKind.Spoiler,
    TextStyleKind.Url, TextStyleKind.Mention, TextStyleKind.MentionName,
    TextStyleKind.Command, TextStyleKind.Hashtag, TextStyleKind.Email, TextStyleKind.Phone
)

internal fun composerEmojiWord(text: String, selection: TextRange?, entities: List<MessageTextEntity>): TextRange? {
    if (selection == null || !selection.collapsed || selection.end !in 0..text.length ||
        text.trimStart().startsWith('/') || parseInlineQuery(text) != null
    ) return null
    val caret = selection.end
    var start = caret
    var end = caret
    while (start > 0 && !text[start - 1].isWhitespace()) start--
    while (end < text.length && !text[end].isWhitespace()) end++
    while (start < end && text[start] in "([{«“\"") start++
    while (end > start && text[end - 1] in ").,!?…:;]}»”\"") end--
    if (caret <= start || caret > end || !suggestionWord.matches(text.substring(start, end))) return null
    if (entities.any { it.kind in excludedEntities && it.offset < end && it.offset + it.length > start }) return null
    return TextRange(start, end)
}

@Composable
internal fun ComposerEmojiSuggestions(
    text: String,
    entities: List<MessageTextEntity>,
    cursor: ComposerCursor,
    conversation: ConversationRepository,
    chatId: Long,
    savedMessages: Boolean,
    observeFile: (Int) -> StateFlow<MediaFileState>,
    downloadFile: (Int) -> Unit,
    editText: ((String, TextRange) -> ComposerTextEdit) -> Unit
) {
    val context = LocalContext.current
    val locales = context.resources.configuration.locales
    val keyboardLocale = context.getSystemService(InputMethodManager::class.java)?.currentInputMethodSubtype?.languageTag
    val languages = remember(locales, keyboardLocale) {
        (listOfNotNull(keyboardLocale?.let { Locale.forLanguageTag(it).language }) +
            List(locales.size()) { locales[it].language } + "en").filter(String::isNotBlank).distinct()
    }
    val range = composerEmojiWord(text, cursor.suggestionSelection(text), entities)
    val word = range?.let { text.substring(it.start, it.end).lowercase(Locale.ROOT) }
    val cache = remember(languages) { LinkedHashMap<String, List<String>>() }
    var suggestions by remember(word, languages) { mutableStateOf(cache[word].orEmpty()) }
    LaunchedEffect(word, languages) {
        if (word == null || word in cache) return@LaunchedEffect
        delay(300)
        val found = conversation.suggestUnicodeEmoji(word, languages).getOrNull() ?: return@LaunchedEffect
        coroutineContext.ensureActive()
        if (cache.size >= 32) cache.remove(cache.keys.first())
        cache[word] = found
        suggestions = found
    }
    val premium by remember(conversation) { conversation.observeIsPremium() }.collectAsStateWithLifecycle(initialValue = null)
    var knownPremium by remember(conversation) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(conversation, savedMessages, suggestions.isNotEmpty(), premium) {
        if (!savedMessages && suggestions.isNotEmpty() && premium == null && knownPremium == null) {
            knownPremium = conversation.isPremiumAccount().getOrNull()
        }
    }
    val allowCustom = customEmojiAllowed(premium ?: knownPremium ?: false, savedMessages)
    val customCache = remember(languages, allowCustom) { LinkedHashMap<List<String>, List<Long>>() }
    var custom by remember(suggestions, allowCustom) { mutableStateOf(customCache[suggestions].orEmpty()) }
    LaunchedEffect(suggestions, allowCustom) {
        if (!allowCustom || suggestions.isEmpty() || suggestions in customCache) return@LaunchedEffect
        val found = conversation.suggestCustomEmoji(chatId, suggestions).getOrNull() ?: return@LaunchedEffect
        coroutineContext.ensureActive()
        if (customCache.size >= 32) customCache.remove(customCache.keys.first())
        customCache[suggestions] = found
        custom = found
    }
    if (range == null || suggestions.isEmpty()) return
    fun replaceWord(edit: (String, TextRange) -> ComposerTextEdit) {
        editText { current, selection ->
            if (current != text || cursor.suggestionSelection(current) != selection ||
                composerEmojiWord(current, selection, entities) != range
            ) ComposerTextEdit(current, selection)
            else edit(current, range)
        }
    }
    val palette = beyGramPalette()
    LazyRow(
        Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(suggestions, key = { "unicode-$it" }) { emoji ->
            Box(Modifier.size(48.dp)) {
                EmojiCell(emoji) {
                    replaceWord { current, target -> insertAtSelection(current, target, emoji).copy(replaced = target) }
                }
            }
        }
        if (custom.isNotEmpty()) item(key = "custom-divider") {
            VerticalDivider(Modifier.width(1.dp).height(24.dp), color = palette.divider)
        }
        items(custom, key = { "custom-$it" }) { id ->
            val customEmoji by remember(conversation, id) { conversation.observeCustomEmoji(id) }.collectAsStateWithLifecycle()
            val emoji = customEmoji?.takeIf { it.customEmojiId == id && it.emoji.isNotBlank() }
            Box(
                Modifier.size(48.dp).then(if (emoji == null) Modifier else Modifier.clickable(role = Role.Button) {
                    replaceWord { current, target -> insertCustomEmojiAtSelection(current, target, emoji) }
                }),
                contentAlignment = Alignment.Center
            ) {
                if (emoji != null) {
                    CustomEmojiImage(emoji, 28.dp, observeFile, downloadFile, animated = false) {
                        Text(emojiPresentation(emoji.emoji), fontSize = 24.sp, fontFamily = SystemEmojiFont)
                    }
                }
            }
        }
    }
}
