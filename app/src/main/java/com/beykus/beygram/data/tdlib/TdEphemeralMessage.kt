package com.beykus.beygram.data.tdlib

import com.beykus.beygram.data.chatmemory.MemoryObservation
import com.beykus.beygram.data.chatmemory.MemorySnapshot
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

/**
 * Immediately strips ALL content-derived ephemeral payload/service/gift/media/keyboard fields on
 * overlay clear while keeping [ChatMessage.isEphemeral] = true, [ChatMessage.isEphemeralClearing] = true,
 * [ChatMessage.isStandaloneEphemeral] preserved, and [ChatMessage.canBeSaved] = false until an
 * atomic refresh replaces it.
 */
internal fun clearEphemeralProjection(message: ChatMessage): ChatMessage = message.copy(
    text = "",
    serviceText = null,
    gift = null,
    isCallEvent = false,
    serviceUserId = 0L,
    expiredMediaKind = null,
    media = null,
    special = null,
    entities = emptyList(),
    inlineKeyboard = emptyList(),
    linkPreview = null,
    isEphemeral = true,
    hasEphemeralOverlay = false,
    isStandaloneEphemeral = message.isStandaloneEphemeral,
    isEphemeralClearing = true,
    canBeSaved = false,
    canViewReactionParticipants = false
)

/** On-screen Chat Memory observation; returns null for service, ephemeral, clearing, or unsavable messages. */
internal fun ChatMessage.toChatMemoryObservation(): MemoryObservation? {
    if (serviceText != null || isEphemeral || isStandaloneEphemeral ||
        hasEphemeralOverlay || isEphemeralClearing || !canBeSaved) return null
    return MemoryObservation(
        chatId = chatId,
        messageId = id,
        isOutgoing = isOutgoing,
        dateSeconds = dateSeconds,
        senderId = senderId,
        senderName = senderName,
        snapshot = MemorySnapshot(text = text, hasAttachment = media != null || special != null)
    )
}

/**
 * Single sequential mutation boundary for message-level ephemeral overlay/refresh transitions.
 * Guarantees that regular edits, content updates, deletions, and new overlays invalidate any
 * in-flight `GetMessage` refresh, and that revision check + store mutation execute atomically
 * under the same lock without unbounded key growth.
 */
internal class TdEphemeralMutationGate(private val maxEntries: Int = 4096) {
    private val lock = Any()
    private val revisions = LinkedHashMap<Pair<Long, Long>, Long>()

    private fun bumpLocked(key: Pair<Long, Long>): Long {
        val next = (revisions.remove(key) ?: 0L) + 1L
        revisions[key] = next
        while (revisions.size > maxEntries) {
            val eldest = revisions.entries.iterator().next().key
            revisions.remove(eldest)
        }
        return next
    }

    inline fun <T> mutate(chatId: Long, messageId: Long, block: () -> T): T = synchronized(lock) {
        bumpLocked(chatId to messageId)
        block()
    }

    inline fun beginClear(chatId: Long, messageId: Long, clearBlock: () -> Unit): Long = synchronized(lock) {
        val rev = bumpLocked(chatId to messageId)
        clearBlock()
        rev
    }

    inline fun applyRefreshIfCurrent(
        chatId: Long,
        messageId: Long,
        expectedRevision: Long,
        applyBlock: () -> Unit
    ): Boolean = synchronized(lock) {
        val key = chatId to messageId
        if (revisions[key] != expectedRevision) return@synchronized false
        applyBlock()
        revisions.remove(key)
        true
    }

    fun invalidate(chatId: Long, messageIds: List<Long>) = synchronized(lock) {
        for (id in messageIds) {
            revisions.remove(chatId to id)
        }
    }

    fun clearAll() = synchronized(lock) {
        revisions.clear()
    }

    internal fun trackedCount(): Int = synchronized(lock) { revisions.size }
}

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

private val LEADING_BOT_COMMAND = Regex("^/([A-Za-z0-9_]{1,64})(?:@([A-Za-z0-9_]{3,32}))?(?:\\s|$)")

/** Extracts `(command, optionalBotUsername)` when [text] starts with a `/command` token. */
internal fun extractLeadingBotCommand(text: String): Pair<String, String?>? {
    val match = LEADING_BOT_COMMAND.find(text.trimStart()) ?: return null
    val cmd = match.groupValues[1].lowercase()
    val targetBot = match.groupValues[2].takeIf { it.isNotEmpty() }?.lowercase()
    return cmd to targetBot
}

/**
 * Returns true when [text] invokes a known `isEphemeral` bot command (either `/cmd` directly or
 * `/cmd@botUsername` matching the chat's bot).
 */
internal fun matchesEphemeralBotCommand(
    text: String,
    botUsername: String?,
    commands: Array<TdApi.BotCommand>?
): Boolean {
    val (cmd, targetBot) = extractLeadingBotCommand(text) ?: return false
    if (targetBot != null && botUsername != null && targetBot != botUsername.lowercase()) {
        return false
    }
    return commands.orEmpty().any {
        it.isEphemeral && it.command.trim().removePrefix("/").trim().lowercase() == cmd
    }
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
