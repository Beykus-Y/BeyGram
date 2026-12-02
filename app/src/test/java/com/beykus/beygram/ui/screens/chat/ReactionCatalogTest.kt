package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.domain.model.EmojiPickerSearchResults
import com.beykus.beygram.domain.model.ReactionOption
import org.junit.Assert.assertEquals
import org.junit.Test

class ReactionCatalogTest {
    private val heart = ReactionOption("❤️")
    private val custom = ReactionOption("", customEmojiId = 42)
    private val paid = ReactionOption("", isPaid = true)
    private val allowed = listOf(heart, custom, paid)

    @Test
    fun keywordResultsAreIntersectedWithServerAllowedOptions() {
        val matches = EmojiPickerSearchResults(
            unicode = listOf("🔥", "❤"), custom = listOf(123L, 42L)
        )
        assertEquals(listOf(heart, custom), filterReactionCatalog(allowed, "love", matches))
    }

    @Test
    fun exactEmojiSearchDoesNotNeedKeywordResults() {
        assertEquals(listOf(heart), filterReactionCatalog(allowed, "❤", null))
        assertEquals(allowed, filterReactionCatalog(allowed, "", null))
    }
}
