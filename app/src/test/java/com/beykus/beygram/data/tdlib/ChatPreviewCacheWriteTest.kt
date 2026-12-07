package com.beykus.beygram.data.tdlib

import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.model.ChatPreview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap

class ChatPreviewCacheWriteTest {
    private fun chat(id: Long, order: Long, unread: Int = 0) = ChatPreview(
        id = id, title = "chat $id", initials = "C", lastMessage = UiText.Raw(""), lastMessageTime = "",
        unreadCount = unread, avatarColorArgb = 0L, order = order
    )

    @Test
    fun `a late GetChat answer does not replace a chat cached while the lookup ran`() {
        val cache = ConcurrentHashMap<Long, ChatPreview>()
        val projection = ChatListProjection()
        val olderAnswer = chat(1L, order = 10L)
        val publishedPreview = chat(1L, order = 10L, unread = 4)

        // GetChat started while chat 1 was absent. Before it answers, an update caches and publishes the chat.
        cache[1L] = publishedPreview
        val published = projection.update(cache, emptyList(), { false }, setOf(1L))
        assertEquals(4, published.main.single().unreadCount)

        // The older answer may fill only an empty slot; it returns the owner and leaves the rows untouched.
        assertSame(publishedPreview, cache.installDiscoveredPreview(1L, olderAnswer))
        assertSame(publishedPreview, cache[1L])
        assertEquals(1, cache.size)

        val after = projection.update(cache, emptyList(), { false }, setOf(1L))
        assertSame(published.main, after.main)
        assertEquals(4, after.main.single().unreadCount)
        assertEquals(after.main, projection.update(cache, emptyList(), { false }).main)
    }

    @Test
    fun `the first answer fills an absent chat and later answers keep it`() {
        val cache = ConcurrentHashMap<Long, ChatPreview>()
        val first = chat(2L, order = 5L)
        val later = chat(2L, order = 5L, unread = 9)

        assertSame(first, cache.installDiscoveredPreview(2L, first))
        assertSame(first, cache.installDiscoveredPreview(2L, later))
        assertSame(first, cache[2L])
        assertEquals(1, cache.size)
    }
}
