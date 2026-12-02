package com.beykus.beygram.ui.screens.chat

import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import com.beykus.beygram.domain.model.MessageTextEntity
import com.beykus.beygram.domain.model.TextStyleKind
import com.beykus.beygram.domain.model.parseInlineQuery
import com.beykus.beygram.domain.repository.ConversationRepository
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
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
    if (start == end || caret == start || !suggestionWord.matches(text.substring(start, end))) return null
    if (entities.any { it.kind in excludedEntities && it.offset < end && it.offset + it.length > start }) return null
    return TextRange(start, end)
}

@Composable
internal fun ComposerEmojiSuggestions(
    text: String,
    entities: List<MessageTextEntity>,
    cursor: ComposerCursor,
    conversation: ConversationRepository,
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
    if (range == null || suggestions.isEmpty()) return
    LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 10.dp)) {
        items(suggestions, key = { it }) { emoji ->
            androidx.compose.foundation.layout.Box(Modifier.size(48.dp)) {
                EmojiCell(emoji) {
                    editText { current, selection ->
                        if (current != text || cursor.suggestionSelection(current) != selection ||
                            composerEmojiWord(current, selection, entities) != range
                        ) {
                            ComposerTextEdit(current, selection)
                        } else {
                            insertAtSelection(current, range, emoji).copy(replaced = range)
                        }
                    }
                }
            }
        }
    }
}
