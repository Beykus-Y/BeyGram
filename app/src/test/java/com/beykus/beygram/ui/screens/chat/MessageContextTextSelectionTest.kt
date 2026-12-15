package com.beykus.beygram.ui.screens.chat

import androidx.compose.ui.graphics.Color
import com.beykus.beygram.domain.model.MessageTextEntity
import com.beykus.beygram.domain.model.TextStyleKind
import com.beykus.beygram.domain.model.inlineCustomEmojiRuns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageContextTextSelectionTest {
    @Test
    fun customEmojiDisplayCollapsesLongFallbacksWithoutShiftingSelectionOutsideThem() {
        val family = "👨‍👩‍👧‍👦"
        val thumbsUp = "👍"
        val source = "A$family B$thumbsUp!"
        val familyStart = source.indexOf(family)
        val thumbsStart = source.indexOf(thumbsUp)
        val entities = listOf(
            MessageTextEntity(familyStart, family.length, TextStyleKind.CustomEmoji, "42"),
            MessageTextEntity(thumbsStart, thumbsUp.length, TextStyleKind.CustomEmoji, "84")
        )
        val runs = inlineCustomEmojiRuns(source, entities, enabled = true)
        val display = contextSelectionDisplay(source, entities, runs, Color.Blue, Color.Gray)

        assertEquals("A🙂 B🙂!", display.text.text)
        assertEquals(familyStart, display.offsetMapping.transformedToOriginal(display.originalToDisplay(familyStart)))
        assertEquals(
            familyStart + family.length,
            display.offsetMapping.transformedToOriginal(display.originalToDisplay(familyStart + family.length))
        )
        assertEquals(thumbsStart, display.offsetMapping.transformedToOriginal(display.originalToDisplay(thumbsStart)))
        assertEquals(
            thumbsStart + thumbsUp.length,
            display.offsetMapping.transformedToOriginal(display.originalToDisplay(thumbsStart + thumbsUp.length))
        )
        val suffix = source.indexOf('!')
        assertEquals(suffix, display.offsetMapping.transformedToOriginal(display.originalToDisplay(suffix)))
    }

    @Test
    fun hiddenCustomEmojiHasNoOverlayOrLookupSlotButVisibleNeighbourDoes() {
        val hiddenEmoji = "👨‍👩‍👧‍👦"
        val visibleEmoji = "👍"
        val source = "A$hiddenEmoji$visibleEmoji!"
        val from = source.indexOf(hiddenEmoji)
        val boundary = source.indexOf(visibleEmoji)
        val emojis = listOf(
            MessageTextEntity(from, hiddenEmoji.length, TextStyleKind.CustomEmoji, "42"),
            MessageTextEntity(boundary, visibleEmoji.length, TextStyleKind.CustomEmoji, "84"),
        )
        val spoiler = MessageTextEntity(from, hiddenEmoji.length, TextStyleKind.Spoiler, "")
        val runs = inlineCustomEmojiRuns(source, emojis, enabled = true)

        val closed = contextSelectionDisplay(source, emojis + spoiler, runs, Color.Blue, Color.Gray)
        // The overlay iterates only display.runs; a filtered id cannot be drawn or request its file.
        assertEquals(listOf(84L), closed.runs.map { it.customEmojiId })
        assertEquals("A$hiddenEmoji🙂!", closed.text.text)
        assertTrue(closed.text.spanStyles.any {
            it.start == from && it.end == boundary && it.item == HiddenSpoilerTextSpan
        })
        assertEquals(boundary, closed.offsetMapping.transformedToOriginal(closed.originalToDisplay(boundary)))

        val allowed = contextSelectionDisplay(source, emojis, runs, Color.Blue, Color.Gray)
        assertEquals(listOf(42L, 84L), allowed.runs.map { it.customEmojiId })
        assertEquals("A🙂🙂!", allowed.text.text)
    }
}
