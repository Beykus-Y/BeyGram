package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.MessageTextEntity
import com.beykus.beygram.domain.model.TextStyleKind
import org.junit.Assert.assertEquals
import org.junit.Test

class TranslationInvalidationTest {
    @Test
    fun keepsUnchangedLocalAndAlbumMembersButInvalidatesEditsAndMissingSources() {
        val members = listOf(
            message(-7, "local"),
            message(11, "caption-one").copy(mediaAlbumId = 99L),
            message(12, "edited").copy(mediaAlbumId = 99L),
            message(13, "same text").copy(entities = listOf(MessageTextEntity(0, 4, TextStyleKind.Bold))),
            message(14, "current"),
        )
        val tracked = setOf(-7L, 11L, 12L, 13L, 14L, 15L)
        val sources = mapOf(
            -7L to ("local" to emptyList<MessageTextEntity>()),
            11L to ("caption-one" to emptyList()),
            12L to ("old caption" to emptyList()),
            13L to ("same text" to emptyList()),
            15L to ("left the current window" to emptyList()),
        )
        assertEquals(setOf(12L, 13L, 14L, 15L), changedTranslationSourceIds(members, tracked, sources))
    }

    @Test
    fun checksTheFirstDuplicateAndNeverReadsTheSameHistoryMoreThanOnce() {
        val backing = (1L..500L).map { message(it, "stable") } + message(499, "ignored duplicate")
        var reads = 0
        val counted = object : AbstractList<ChatMessage>() {
            override val size = backing.size
            override fun get(index: Int): ChatMessage {
                reads++
                return backing[index]
            }
        }
        val tracked = (400L..500L).toSet() + 501L
        val sources = tracked.associateWith { "stable" to emptyList<MessageTextEntity>() }

        assertEquals(emptySet<Long>(), changedTranslationSourceIds(counted, emptySet(), sources))
        assertEquals(0, reads)
        assertEquals(setOf(501L), changedTranslationSourceIds(counted, tracked, sources))
        assertEquals(backing.size, reads)
    }

    private fun message(id: Long, text: String) = ChatMessage(
        id = id, chatId = 1L, text = text, time = "10:00", isOutgoing = false, senderId = 1L,
    )
}
