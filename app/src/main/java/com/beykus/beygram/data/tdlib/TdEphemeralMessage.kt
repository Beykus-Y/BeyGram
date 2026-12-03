package com.beykus.beygram.data.tdlib

import org.drinkless.tdlib.TdApi

/**
 * TDLib 1.8.71 `ephemeralMessageContent` MUST be shown instead of regular `Message.content` and
 * `Message.replyMarkup` while present, and its own `canBeSaved` flag governs saving/export.
 */
internal fun TdApi.Message.hasEphemeralContent(): Boolean = ephemeralContent != null

internal fun TdApi.Message.effectiveContent(): TdApi.MessageContent =
    ephemeralContent?.content ?: content

internal fun TdApi.Message.effectiveReplyMarkup(): TdApi.ReplyMarkup? {
    val ephemeral = ephemeralContent
    return if (ephemeral != null) ephemeral.replyMarkup else replyMarkup
}

internal fun TdApi.Message.effectiveCanBeSaved(): Boolean {
    val ephemeral = ephemeralContent
    return ephemeral?.canBeSaved ?: canBeSaved
}

/**
 * Verifies that a re-fetched upgraded gift still matches the confirmed Stars-only off-chain
 * resale price before dispatching `SendResoldGift` (on-chain resale requires a different API).
 */
internal fun canDispatchStarResalePurchase(
    name: String,
    gift: TdApi.UpgradedGift,
    ownId: Long,
    confirmedStars: Long
): Boolean {
    if (gift.name != name || gift.usesOnChainResale) return false
    val owner = gift.ownerId as? TdApi.MessageSenderUser
    if (owner?.userId == ownId) return false
    val price = gift.resaleParameters
    return com.beykus.beygram.domain.model.resalePriceMatches(
        confirmedStars,
        price?.starCount,
        price?.gramOnly != false
    )
}
