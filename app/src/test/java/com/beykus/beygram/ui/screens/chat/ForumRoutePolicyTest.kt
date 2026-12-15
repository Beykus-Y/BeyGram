package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.domain.model.ForumTopic
import com.beykus.beygram.domain.model.ForumTopicsPage
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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

    @Test
    fun refreshKeepsVisiblePagesButNewTargetsStartClean() {
        val visible = Result.success(ForumTopicsPage(listOf(ForumTopic(9L, "Visible topic")), isComplete = false))

        assertSame(visible.getOrNull(), forumTopicsResultAtRequestStart(visible, true, true)?.getOrNull())
        assertNull(forumTopicsResultAtRequestStart(Result.failure(IllegalStateException()), true, true))
        assertNull(forumTopicsResultAtRequestStart(visible, false, true))
        assertNull(forumTopicsResultAtRequestStart(null, null, true))
        assertTrue(forumTopicsResultAtRequestStart(visible, true, false)?.isSuccess == true)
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
