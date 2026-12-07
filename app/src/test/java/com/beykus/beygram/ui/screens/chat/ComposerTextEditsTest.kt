package com.beykus.beygram.ui.screens.chat

import androidx.compose.ui.text.TextRange
import com.beykus.beygram.domain.model.CustomEmoji
import com.beykus.beygram.domain.model.MessageTextEntity
import com.beykus.beygram.domain.model.TextStyleKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ComposerTextEditsTest {
    @Test fun identicalDictationConsumesAReversedSelectionWithoutWritingTheDraft() {
        val before = "Before formatted after"
        val start = before.indexOf("formatted")
        val end = start + "formatted".length
        val cursor = ComposerCursor()
        cursor.update(before, TextRange(end, start))

        val reversed = cursor.selectionFor(before)
        assertEquals(TextRange(end, start), reversed)
        val edit = insertDictationText(before, reversed, "formatted")

        assertEquals(before, edit.text)
        assertEquals(TextRange(start, end), edit.replaced)
        // This return value is the production gate for both text and formatting writes.
        assertFalse(cursor.applyEdit(before, edit))
        assertEquals(TextRange(end), cursor.selectionFor(before))
    }

    @Test fun customEmojiUsesTheSelectedUtf16OccurrenceEvenWithIdenticalGlyphs() {
        val before = "😀 😀"
        val oldFirst = MessageTextEntity(0, 2, TextStyleKind.CustomEmoji, "1")
        val oldSecond = MessageTextEntity(3, 2, TextStyleKind.CustomEmoji, "2")
        val bold = MessageTextEntity(0, 5, TextStyleKind.Bold)
        val edit = insertCustomEmojiAtSelection(before, TextRange(5, 3), CustomEmoji(10, 20, "😀", "image/webp"))

        assertEquals(before, edit.text)
        assertEquals(TextRange(5), edit.selection)
        assertEquals(
            listOf(oldFirst, bold, oldSecond.copy(argument = "10")),
            edit.entitiesAfter(before, listOf(oldFirst, oldSecond, bold))
        )
    }

    @Test
    fun emojiGoesToTheCursorAndTheCursorMovesPastIt() {
        val edit = insertAtSelection("hello world", TextRange(5), "😀")
        assertEquals("hello😀 world", edit.text)
        assertEquals(TextRange(5 + "😀".length), edit.selection)
    }

    @Test
    fun emojiReplacesTheSelection() {
        val edit = insertAtSelection("hello world", TextRange(6, 11), "👍")
        assertEquals("hello 👍", edit.text)
    }

    @Test
    fun backspaceRemovesOneWholeEmojiBeforeTheCursor() {
        val family = "👨‍👩‍👧"
        val text = "a${family}b"
        val edit = deleteBeforeSelection(text, TextRange(1 + family.length))
        assertEquals("ab", edit.text)
        assertEquals(TextRange(1), edit.selection)
    }

    @Test
    fun backspaceRemovesTheSelectionAndDoesNothingAtTheStart() {
        assertEquals("ad", deleteBeforeSelection("abcd", TextRange(1, 3)).text)
        assertEquals("abcd", deleteBeforeSelection("abcd", TextRange(0)).text)
    }

    @Test
    fun cursorFallsBackToTheEndForTextTheFieldHasNotSeen() {
        val cursor = ComposerCursor()
        cursor.update("abc", TextRange(1))
        assertEquals(TextRange(1), cursor.selectionFor("abc"))
        assertEquals(TextRange(4), cursor.selectionFor("abcd"))
    }

    @Test
    fun dictationInsertsAtTheCursorWithOneSeparatingSpace() {
        val edit = insertDictationText("hello", TextRange(5), "world")
        assertEquals("hello world", edit.text)
        assertEquals(TextRange(11), edit.selection)
    }

    @Test
    fun dictationKeepsExistingWhitespaceAndAddsNone() {
        assertEquals("hello world", insertDictationText("hello ", TextRange(6), "world").text)
        assertEquals("hello\nworld", insertDictationText("hello\n", TextRange(6), "world").text)
    }

    @Test
    fun dictationReplacesTheSelectionAndDoesNotTouchAdjacentSpaces() {
        assertEquals("hello brave world", insertDictationText("hello old world", TextRange(6, 9), "brave").text)
        assertEquals("say hello", insertDictationText("say ", TextRange(4), "hello").text)
    }

    @Test
    fun dictationReplacementUsesTheKnownSelectionRangeForEntities() {
        val before = "First line\n😀 note\nlast line"
        val selectedEmojiStart = "First line\n".length
        val selectedEmojiEnd = selectedEmojiStart + "😀".length
        val customEmoji = MessageTextEntity(selectedEmojiStart, "😀".length, TextStyleKind.CustomEmoji, "42")
        val trailingBold = MessageTextEntity(before.indexOf("last"), 4, TextStyleKind.Bold)

        val edit = insertDictationText(
            before,
            TextRange(selectedEmojiStart, selectedEmojiEnd),
            "😀 spoken",
        )

        assertEquals("First line\n😀 spoken note\nlast line", edit.text)
        assertEquals(TextRange(selectedEmojiStart + "😀 spoken".length), edit.selection)
        assertEquals(
            listOf(trailingBold.copy(offset = edit.text.indexOf("last"))),
            edit.entitiesAfter(before, listOf(customEmoji, trailingBold)),
        )
    }

    @Test
    fun blankDictationResultIsANoOp() {
        val edit = insertDictationText("hello", TextRange(2), "   ")
        assertEquals("hello", edit.text)
        assertEquals(TextRange(2), edit.selection)
    }
}
