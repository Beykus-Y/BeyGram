package com.beykus.beygram.ui.screens.chat

import androidx.compose.ui.graphics.Color
import com.beykus.beygram.domain.model.MessageTextEntity
import com.beykus.beygram.domain.model.TextStyleKind
import com.beykus.beygram.domain.model.inlineCustomEmojiRuns
import org.junit.Assert.assertEquals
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
}
