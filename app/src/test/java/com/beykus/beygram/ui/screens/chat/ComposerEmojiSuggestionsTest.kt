package com.beykus.beygram.ui.screens.chat

import androidx.compose.ui.text.TextRange
import com.beykus.beygram.domain.model.MessageTextEntity
import com.beykus.beygram.domain.model.TextStyleKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ComposerEmojiSuggestionsTest {
    @Test
    fun replacesOnlyTheWordUnderTheCaretAndKeepsFormatting() {
        val text = "🙂 привет\nworld"
        val entities = listOf(
            MessageTextEntity(3, 6, TextStyleKind.Bold),
            MessageTextEntity(10, 5, TextStyleKind.Italic)
        )
        val range = requireNotNull(composerEmojiWord(text, TextRange(6), entities))
        val edit = insertAtSelection(text, range, "👋").copy(replaced = range)

        assertEquals(TextRange(3, 9), range)
        assertEquals("🙂 👋\nworld", edit.text)
        assertEquals(TextRange(5), edit.selection)
        assertEquals(
            listOf(MessageTextEntity(3, 2, TextStyleKind.Bold), MessageTextEntity(6, 5, TextStyleKind.Italic)),
            edit.entitiesAfter(text, entities)
        )
    }

    @Test
    fun rejectsSelectionsCommandsInlineQueriesAndSensitiveEntities() {
        assertNull(composerEmojiWord("hello", TextRange(1, 3), emptyList()))
        assertNull(composerEmojiWord("/start hello", TextRange(12), emptyList()))
        assertNull(composerEmojiWord("@inlinebot hello", TextRange(16), emptyList()))
        assertNull(composerEmojiWord("example.com", TextRange(7), emptyList()))
        assertNull(composerEmojiWord("hello", TextRange(5), listOf(MessageTextEntity(0, 5, TextStyleKind.Spoiler))))
    }

    @Test
    fun ignoresUncommittedImeCompositionAndStaleCursor() {
        val cursor = ComposerCursor()
        cursor.update("hello", TextRange(5), composing = true)
        assertNull(cursor.suggestionSelection("hello"))
        cursor.update("hello", TextRange(5))
        assertEquals(TextRange(5), cursor.suggestionSelection("hello"))
        assertNull(cursor.suggestionSelection("world"))
    }
}
