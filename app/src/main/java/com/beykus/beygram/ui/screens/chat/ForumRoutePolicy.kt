package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.domain.model.ForumTopicsPage

/** Rejects late forum responses after a chat/account/repository switch or a forum flag change. */
internal fun <AccountId> isCurrentForumRequest(
    targetAccountId: AccountId,
    currentAccountId: AccountId,
    targetChatId: Long,
    currentChatId: Long,
    targetRepository: Any,
    currentRepository: Any,
    forumConfirmed: Boolean
): Boolean = targetAccountId == currentAccountId &&
    targetChatId == currentChatId &&
    targetRepository === currentRepository &&
    forumConfirmed

/** Keeps visible pages during a refresh, but starts clean for a new/unknown forum target or a first-page retry. */
internal fun forumTopicsResultAtRequestStart(
    previous: Result<ForumTopicsPage?>?,
    wasForumConfirmed: Boolean?,
    isForumConfirmed: Boolean
): Result<ForumTopicsPage?>? {
    if (!isForumConfirmed) return Result.success(null)
    if (wasForumConfirmed == false) return null
    if (previous?.isFailure == true || previous?.getOrNull()?.topics.isNullOrEmpty()) return null
    return previous
}
