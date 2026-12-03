package com.beykus.beygram.ui.screens.chat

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
