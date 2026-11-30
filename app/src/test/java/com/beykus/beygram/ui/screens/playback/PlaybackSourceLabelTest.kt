package com.beykus.beygram.ui.screens.playback

import com.beykus.beygram.playback.PlaybackOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PlaybackSourceLabelTest {
    @Test
    fun sameChatWithDifferentMessagesKeepsOneKey() {
        val first = PlaybackOrigin(chatId = 10L, messageId = 1L, accountId = "a")
        val second = PlaybackOrigin(chatId = 10L, messageId = 2L, accountId = "a")
        assertEquals(first.chatKey(), second.chatKey())
    }

    @Test
    fun differentChatOrAccountChangesKey() {
        val base = PlaybackOrigin(chatId = 10L, messageId = 1L, accountId = "a")
        assertNotEquals(base.chatKey(), PlaybackOrigin(chatId = 11L, messageId = 1L, accountId = "a").chatKey())
        assertNotEquals(base.chatKey(), PlaybackOrigin(chatId = 10L, messageId = 1L, accountId = "b").chatKey())
    }
}
