package com.beykus.beygram.ui.screens.chat

import android.icu.text.BreakIterator
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuDropdownProvider
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit

import com.beykus.beygram.domain.model.MessageTextEntity
import com.beykus.beygram.domain.model.TextStyleKind
import com.beykus.beygram.domain.model.validTextEntities
import com.beykus.beygram.domain.model.inlineCustomEmojiRuns
import com.beykus.beygram.domain.model.CustomEmoji
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.InlineCustomEmojiRun
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.accessibility.systemReducedMotion
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

internal data class SelectedMessageQuote(
    val text: String,
    val position: Int,
    val entities: List<MessageTextEntity> = emptyList()
)

/** TDLib positions are UTF-16 code units. Do not reinterpret a quote by searching for its text. */
internal fun selectedMessageQuote(
    source: String,
    range: TextRange,
    entities: List<MessageTextEntity> = emptyList(),
    maxLength: Int = 1024
): SelectedMessageQuote? {
    val start = range.min
    val end = range.max
    if (start < 0 || end > source.length || start >= end || source.codePointCount(start, end) > maxLength) return null
    val graphemes = BreakIterator.getCharacterInstance().apply { setText(source) }
    if (!graphemes.isBoundary(start) || !graphemes.isBoundary(end)) return null
    val text = source.substring(start, end)
    if (text.isBlank()) return null
    val fragmentEntities = validTextEntities(source, entities).mapNotNull { entity ->
        val from = maxOf(start, entity.offset)
        val until = minOf(end, entity.offset + entity.length)
        if (from >= until) return@mapNotNull null
        if (entity.kind == TextStyleKind.Spoiler) return null
        if (entity.kind == TextStyleKind.CustomEmoji &&
            (from != entity.offset || until != entity.offset + entity.length)
        ) return null
        entity.copy(offset = from - start, length = until - from)
    }
    return SelectedMessageQuote(text, start, fragmentEntities)
}

@Stable
internal class MessageContextTextSelection(val source: String, val entities: List<MessageTextEntity>) {
    var value by mutableStateOf(TextFieldValue(source))
        private set

    val selectedText: String? get() = value.selection.takeUnless { it.collapsed }
        ?.let { source.substring(it.min, it.max) }

    fun update(next: TextFieldValue) {
        if (next.text == source) value = next
    }
    fun selectAll() { value = value.copy(selection = TextRange(0, source.length)) }
    fun clear() { value = value.copy(selection = TextRange(value.selection.end)) }
}

/** Display replacement for a custom-emoji run while preserving native selection offsets in [source]. */
internal data class ContextSelectionEmojiRun(val customEmojiId: Long, val start: Int, val end: Int)

internal data class ContextSelectionDisplay(
    val text: AnnotatedString,
    val offsetMapping: OffsetMapping,
    val runs: List<ContextSelectionEmojiRun>,
    val originalToDisplay: (Int) -> Int
)

internal fun contextSelectionDisplay(
    source: String,
    entities: List<MessageTextEntity>,
    emojiRuns: List<InlineCustomEmojiRun>,
    accent: Color,
    secondary: Color
): ContextSelectionDisplay {
    val validEntities = validTextEntities(source, entities)
    // The passive selection copy has no spoiler reveal action/state. Never request media behind its hidden spans.
    val hidden = validEntities.filter { it.kind == TextStyleKind.Spoiler }
    val runs = emojiRuns.filterNot { it.isConcealedBy(hidden) }.sortedBy { it.offset }.map {
        ContextSelectionEmojiRun(it.customEmojiId, it.offset, it.end)
    }
    fun sourceToDisplay(offset: Int): Int {
        var shift = 0
        for (run in runs) {
            if (offset <= run.start) return offset - shift
            if (offset < run.end) return run.start - shift
            shift += run.end - run.start - 2
        }
        return (offset - shift).coerceIn(0, source.length - shift)
    }
    fun displayToSource(offset: Int): Int {
        var shift = 0
        for (run in runs) {
            val displayStart = run.start - shift
            if (offset <= displayStart) return (offset + shift).coerceIn(0, source.length)
            if (offset < displayStart + 2) return run.start
            shift += run.end - run.start - 2
        }
        return (offset + shift).coerceIn(0, source.length)
    }
    val mapping = object : OffsetMapping {
        override fun originalToTransformed(offset: Int) = sourceToDisplay(offset)
        override fun transformedToOriginal(offset: Int) = displayToSource(offset)
    }
    val transformed = buildAnnotatedString {
        var cursor = 0
        for (run in runs) {
            append(source.substring(cursor, run.start))
            append("🙂")
            cursor = run.end
        }
        append(source.substring(cursor))
        validEntities.forEach { entity ->
            val start = sourceToDisplay(entity.offset)
            val end = sourceToDisplay(entity.offset + entity.length)
            if (start < end) addStyle(entitySpan(entity.kind, accent, secondary), start, end)
        }
        runs.forEach { run ->
            val start = sourceToDisplay(run.start)
            addStyle(SpanStyle(color = Color.Transparent, textDecoration = TextDecoration.None), start, start + 2)
        }
        // Conceal the original text at the same offsets without substituting a differently sized glyph.
        hidden.forEach { entity ->
            val start = sourceToDisplay(entity.offset)
            val end = sourceToDisplay(entity.offset + entity.length)
            if (start < end) addStyle(HiddenSpoilerTextSpan, start, end)
        }
    }
    return ContextSelectionDisplay(transformed, mapping, runs, ::sourceToDisplay)
}

/** The context scene draws its own actions while the read-only field provides native selection handles. */
private object SceneSelectionMenuProvider : TextContextMenuProvider {
    override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) = Unit
}

@Composable
internal fun ContextSelectableMessageText(
    selection: MessageContextTextSelection,
    color: Color,
    size: TextUnit,
    lineHeight: TextUnit,
    onTextLayout: (TextLayoutResult) -> Unit,
    observeCustomEmoji: ((Long) -> StateFlow<CustomEmoji?>)?,
    observeFile: ((Int) -> StateFlow<MediaFileState>)?,
    downloadFile: ((Int) -> Unit)?
) {
    val palette = beyGramPalette()
    val density = LocalDensity.current
    val canRenderEmoji = observeCustomEmoji != null && observeFile != null && downloadFile != null &&
        LocalChatAnimationPreferences.current.animatedEmoji && !systemReducedMotion()
    val emojiRuns = remember(selection.source, selection.entities, canRenderEmoji) {
        inlineCustomEmojiRuns(selection.source, selection.entities, enabled = canRenderEmoji)
    }
    val display = remember(selection.source, selection.entities, emojiRuns, palette.accentInk, palette.textSecondary) {
        contextSelectionDisplay(selection.source, selection.entities, emojiRuns, palette.accentInk, palette.textSecondary)
    }
    var layout by remember(selection.source, selection.entities) { mutableStateOf<TextLayoutResult?>(null) }
    val emojiSize = with(density) { size.toDp() }
    CompositionLocalProvider(
        LocalTextContextMenuToolbarProvider provides SceneSelectionMenuProvider,
        LocalTextContextMenuDropdownProvider provides SceneSelectionMenuProvider
    ) {
        Box {
            BasicTextField(
                value = selection.value,
                onValueChange = selection::update,
                readOnly = true,
                visualTransformation = VisualTransformation { TransformedText(display.text, display.offsetMapping) },
                textStyle = TextStyle(color = color, fontSize = size, fontFamily = FontFamily.Default, lineHeight = lineHeight),
                onTextLayout = { result ->
                    layout = result
                    onTextLayout(result)
                }
            )
            if (canRenderEmoji && observeCustomEmoji != null && observeFile != null && downloadFile != null) {
                val textLayout = layout
                if (textLayout != null) display.runs.forEach { run ->
                    val displayOffset = display.originalToDisplay(run.start)
                    if (displayOffset in 0 until textLayout.layoutInput.text.length) {
                        val bounds = textLayout.getBoundingBox(displayOffset)
                        val y = bounds.top + ((bounds.height - with(density) { size.toPx() }) / 2f)
                        Box(
                            Modifier.absoluteOffset {
                                IntOffset(bounds.left.roundToInt(), y.roundToInt())
                            }.size(emojiSize)
                        ) {
                            InlineCustomEmojiGlyph(
                                run.customEmojiId, selection.source.substring(run.start, run.end), size,
                                observeCustomEmoji, observeFile, downloadFile
                            )
                        }
                    }
                }
            }
        }
    }
}
