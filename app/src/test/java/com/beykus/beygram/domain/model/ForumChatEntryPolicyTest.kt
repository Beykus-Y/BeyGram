package com.beykus.beygram.domain.model

import com.beykus.beygram.domain.UiText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ForumChatEntryPolicyTest {
    @Test
    fun onlyConfirmedForumSupergroupsUseTheTopicEntry() {
        assertFalse(chat().hasConfirmedForumTopics()) // private chat
        assertFalse(chat(isGroup = true).hasConfirmedForumTopics()) // basic group or ordinary supergroup
        assertFalse(chat(isGroup = true, isChannel = true).hasConfirmedForumTopics()) // broadcast channel
        assertFalse(chat(isGroup = true).hasConfirmedForumTopics()) // unknown forum metadata stays neutral
        assertTrue(chat(isGroup = true, isForum = true).hasConfirmedForumTopics())
    }

    private fun chat(
        isGroup: Boolean = false,
        isChannel: Boolean = false,
        isForum: Boolean = false
    ) = ChatPreview(
        id = 1L,
        title = "Chat",
        initials = "C",
        lastMessage = UiText.Raw(""),
        lastMessageTime = "",
        unreadCount = 0,
        avatarColorArgb = 0L,
        isGroup = isGroup,
        isChannel = isChannel,
        isForum = isForum
    )
}
