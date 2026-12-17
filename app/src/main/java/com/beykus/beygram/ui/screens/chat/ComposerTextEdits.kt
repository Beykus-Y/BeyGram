package com.beykus.beygram.ui.screens.chat

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.TextRange
import com.beykus.beygram.domain.model.CustomEmoji
import com.beykus.beygram.domain.model.MessageDraft
import com.beykus.beygram.domain.model.MessageTextEntity
import com.beykus.beygram.domain.model.validTextEntities
import com.beykus.beygram.domain.model.TextStyleKind
import com.beykus.beygram.domain.model.adjustTextEntities
import com.beykus.beygram.domain.model.adjustTextEntitiesForReplacement
import java.text.BreakIterator

/** Result of an edit made outside the text field: the new text and where the cursor goes. */
internal data class ComposerTextEdit(
    val text: String,
    val selection: TextRange,
    val replaced: TextRange? = null,
    val insertedEntity: MessageTextEntity? = null
) {
    fun entitiesAfter(before: String, entities: List<MessageTextEntity>): List<MessageTextEntity> {
        val range = replaced ?: return adjustTextEntities(before, text, entities)
        val adjusted = adjustTextEntitiesForReplacement(text, entities, range.min, range.max, selection.end)
        return if (insertedEntity != null) adjusted + insertedEntity else adjusted
    }
}

/** Identifies the chat/topic/reply/edit target a dictation started in. */
internal data class DictationDraftOwner(
    val accountId: String,
    val chatId: Long,
    val topicId: Long,
    val sendTopicId: Long,
    val replyToMessageId: Long?,
    val editMessageId: Long?,
)

/**
 * Shares the composer field's selection with the emoji panel, which edits the text from outside the field. It is a
 * holder observed only by the suggestions panel, so cursor moves do not recompose the chat screen.
 */
internal class ComposerCursor {
    private data class Input(val text: String, val selection: TextRange, val composing: Boolean)
    private data class DictationTarget(val owner: DictationDraftOwner, val text: String, val selection: TextRange)

    private val input = mutableStateOf<Input?>(null)
    private var dictationTarget: DictationTarget? = null

    /** Snapshot before the recorder or microphone permission UI takes focus from the field. */
    fun captureDictationTarget(owner: DictationDraftOwner, text: String) {
        dictationTarget = DictationTarget(owner, text, selectionFor(text))
    }

    fun clearDictationTarget() {
        dictationTarget = null
    }

    fun matchesDictationOwner(owner: DictationDraftOwner): Boolean = dictationTarget?.owner == owner

    fun dictationSelection(owner: DictationDraftOwner, text: String): TextRange? {
        val target = dictationTarget ?: return null
        // A late final result must not follow the user into another chat/topic/reply/edit target.
        if (target.owner != owner) return null
        // A newly changed draft can be appended to explicitly, never overwritten at stale offsets.
        return if (target.text == text) target.selection else TextRange(text.length)
    }

    fun consumeDictationSelection(owner: DictationDraftOwner, text: String): TextRange? {
        val selection = dictationSelection(owner, text)
        clearDictationTarget()
        return selection
    }

    /**
     * Accept only an insertion observed in the repository's synchronous draft flow. Compose may
     * still display an older draft; it is never used as the update or acceptance precondition.
     */
    fun commitDictationDraft(
        owner: DictationDraftOwner,
        recognized: String,
        readDraft: () -> MessageDraft,
        onDraftChanged: () -> Unit = {},
        updateDraft: ((MessageDraft) -> MessageDraft) -> Unit,
    ): Boolean {
        if (recognized.isBlank()) return false
        val before = readDraft()
        if (before.replyToMessageId != owner.replyToMessageId) return false
        val selection = dictationSelection(owner, before.text) ?: return false
        val edit = insertDictationText(before.text, selection, recognized)
        if (edit.text == before.text && edit.replaced?.collapsed == false) {
            // The confirmed text is already present. Consume the selected range without a write:
            // treating it as a replacement could discard the existing formatting inside that range.
            if (readDraft() != before) return false
            applyEdit(before.text, edit)
            clearDictationTarget()
            return true
        }
        val edited = before.copy(text = edit.text, entities = validTextEntities(
            edit.text, edit.entitiesAfter(before.text, before.entities)
        ))
        if (edited == before) return false
        var applied = false
        try {
            updateDraft { current ->
                applied = current == before
                if (applied) edited else current
            }
        } catch (_: Exception) {
            return false
        }
        if (!applied || readDraft() != edited) return false
        applyEdit(before.text, edit)
        clearDictationTarget()
        onDraftChanged()
        return true
    }

    /** Called by the field on every value change, including cursor moves. */
    fun update(text: String, selection: TextRange, composing: Boolean = false) {
        input.value = Input(text, selection, composing)
    }

    /** Adopt the edit's selection, and report whether the backing text/entities must be written. */
    fun applyEdit(before: String, edit: ComposerTextEdit): Boolean {
        val changesDraft = edit.text != before || edit.insertedEntity != null
        // An identical dictation replacement still consumes the selection but preserves existing formatting.
        if (changesDraft || edit.replaced?.collapsed == false) update(edit.text, edit.selection)
        return changesDraft
    }

    fun suggestionSelection(text: String): TextRange? =
        input.value?.takeIf { it.text == text && !it.composing }?.selection

    /** The selection for [text]; the end of the text when the field has not reported this text yet. */
    fun selectionFor(text: String): TextRange =
        input.value?.takeIf { it.text == text }?.let { clampSelection(it.selection, text.length) }
            ?: TextRange(text.length)
}

private fun clampSelection(selection: TextRange, length: Int): TextRange =
    TextRange(selection.start.coerceIn(0, length), selection.end.coerceIn(0, length))

/** Inserts [insert] at the cursor, replacing the selected text if there is any. */
internal fun insertAtSelection(text: String, selection: TextRange, insert: String): ComposerTextEdit {
    val range = clampSelection(selection, text.length)
    val next = text.substring(0, range.min) + insert + text.substring(range.max)
    return ComposerTextEdit(next, TextRange(range.min + insert.length))
}

internal fun insertCustomEmojiAtSelection(text: String, selection: TextRange, emoji: CustomEmoji): ComposerTextEdit {
    val range = clampSelection(selection, text.length)
    val glyph = emoji.emoji
    if (glyph.isBlank() || emoji.customEmojiId <= 0L) return ComposerTextEdit(text, range)
    return insertAtSelection(text, range, glyph).copy(
        replaced = range,
        insertedEntity = MessageTextEntity(range.min, glyph.length, TextStyleKind.CustomEmoji, emoji.customEmojiId.toString())
    )
}

/**
 * Backspace at the cursor: removes the selected text, or the user-perceived character before the cursor. BreakIterator
 * keeps a surrogate pair, a combining mark or a ZWJ emoji sequence together, so one press removes one visible symbol.
 */
internal fun deleteBeforeSelection(text: String, selection: TextRange): ComposerTextEdit {
    val range = clampSelection(selection, text.length)
    if (!range.collapsed) return ComposerTextEdit(text.substring(0, range.min) + text.substring(range.max), TextRange(range.min))
    if (range.min == 0) return ComposerTextEdit(text, TextRange.Zero)
    val boundaries = BreakIterator.getCharacterInstance()
    boundaries.setText(text)
    val start = boundaries.preceding(range.min).coerceAtLeast(0)
    return ComposerTextEdit(text.substring(0, start) + text.substring(range.min), TextRange(start))
}
