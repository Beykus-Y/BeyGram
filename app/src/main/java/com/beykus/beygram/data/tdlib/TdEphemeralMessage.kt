package com.beykus.beygram.data.tdlib

import com.beykus.beygram.domain.model.BotCommand
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.MessageCapabilities
import org.drinkless.tdlib.TdApi

/**
 * TDLib 1.8.71 defines two distinct ephemeral mechanisms:
 * 1. `Message.ephemeralContent != null`: an overlay that MUST be shown instead of regular `content`/`replyMarkup`.
 * 2. `Message.receiverId != null`: a standalone ephemeral message addressed to a specific recipient.
 */
internal fun TdApi.Message.hasEphemeralOverlay(): Boolean = ephemeralContent != null

internal fun TdApi.Message.isStandaloneEphemeral(): Boolean = receiverId != null

internal fun TdApi.Message.isEphemeralMessage(): Boolean =
    hasEphemeralOverlay() || isStandaloneEphemeral()

/** Compatibility alias for overlay checks. */
internal fun TdApi.Message.hasEphemeralContent(): Boolean = hasEphemeralOverlay()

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

/** Immediately strips ephemeral payload/keyboard on overlay clear before async GetMessage completes. */
internal fun clearEphemeralProjection(message: ChatMessage): ChatMessage = message.copy(
    text = "",
    media = null,
    special = null,
    entities = emptyList(),
    inlineKeyboard = emptyList(),
    linkPreview = null,
    isEphemeral = false,
    hasEphemeralOverlay = false,
    canViewReactionParticipants = false
)

/**
 * Enforces `effectiveCanBeSaved` and ephemeral restrictions on message action capabilities so
 * unsaveable/ephemeral payloads cannot be copied, forwarded, saved, or replied-to as regular messages.
 */
internal fun messageCapabilitiesFor(
    properties: TdApi.MessageProperties,
    message: TdApi.Message,
    isEditable: (TdApi.MessageContent) -> Boolean
): MessageCapabilities {
    val ephemeral = message.isEphemeralMessage()
    val savable = message.effectiveCanBeSaved()
    val effective = message.effectiveContent()
    return MessageCapabilities(
        properties.canBeReplied && !ephemeral,
        properties.canBeCopied && savable && !ephemeral && isEditable(effective),
        properties.canBeEdited && !ephemeral && message.isOutgoing && isEditable(effective),
        properties.canBeDeletedOnlyForSelf,
        properties.canBeDeletedForAllUsers,
        canForward = properties.canBeForwarded && savable && !ephemeral,
        canSave = properties.canBeSaved && savable && !ephemeral,
        canPin = properties.canBePinned && !ephemeral,
        canGetLink = properties.canGetLink && !ephemeral
    )
}

/** Drops bot commands marked `isEphemeral` until `SendEphemeralMessage` dispatch is implemented. */
internal fun filterSupportedBotCommands(commands: Array<TdApi.BotCommand>?): List<BotCommand> =
    commands.orEmpty().mapNotNull { command ->
        if (command.isEphemeral) return@mapNotNull null
        val name = command.command.trim().removePrefix("/").trim()
        if (name.isEmpty()) null else BotCommand(name, command.description.trim())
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
