package com.beykus.beygram.ui.screens.chat

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ForumRoutePolicyTest {
    private val repository = Any()

    @Test
    fun acceptsOnlyTheStillSelectedConfirmedForum() {
        assertTrue(target())
        assertFalse(target(currentAccountId = "account-b"))
        assertFalse(target(currentChatId = 42L))
        assertFalse(target(currentRepository = Any()))
        assertFalse(target(forumConfirmed = false))
    }

    private fun target(
        currentAccountId: String = "account-a",
        currentChatId: Long = 41L,
        currentRepository: Any = repository,
        forumConfirmed: Boolean = true
    ) = isCurrentForumRequest(
        targetAccountId = "account-a",
        currentAccountId = currentAccountId,
        targetChatId = 41L,
        currentChatId = currentChatId,
        targetRepository = repository,
        currentRepository = currentRepository,
        forumConfirmed = forumConfirmed
    )
}
