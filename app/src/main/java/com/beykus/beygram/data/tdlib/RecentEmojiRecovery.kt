package com.beykus.beygram.data.tdlib

import android.icu.lang.UCharacter
import android.icu.lang.UProperty
import android.icu.text.BreakIterator
import android.os.SystemClock
import com.beykus.beygram.domain.model.RecentEmojiHistory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.TdApi

/** The few TDLib reads the recovery needs; a fake implements them in tests without a native client. */
internal interface RecentEmojiSource {
    suspend fun meId(): Long

    suspend fun chatIds(limit: Int): List<Long>

    suspend fun skipChat(chatId: Long): Boolean

    suspend fun ownMessages(chatId: Long, senderId: Long, limit: Int): List<TdApi.Message>
}

/** TDLib implementation: only cached/served own messages, never the full account history. */
internal class TdRecentEmojiSource(private val request: TdRequests) : RecentEmojiSource {
    override suspend fun meId(): Long = read(TdApi.GetMe()).id

    override suspend fun chatIds(limit: Int): List<Long> {
        // A missing/partially loaded list is not an error here: GetChats still returns what TDLib knows.
        try {
            read(TdApi.LoadChats(TdApi.ChatListMain(), limit))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Keep going with the chats already known.
        }
        return read(TdApi.GetChats(TdApi.ChatListMain(), limit)).chatIds?.toList().orEmpty()
    }

    override suspend fun skipChat(chatId: Long): Boolean {
        val chat = read(TdApi.GetChat(chatId))
        return chat.type is TdApi.ChatTypeSecret || chat.hasProtectedContent
    }

    override suspend fun ownMessages(chatId: Long, senderId: Long, limit: Int): List<TdApi.Message> =
        read(
            TdApi.SearchChatMessages(
                chatId,
                null,
                "",
                TdApi.MessageSenderUser(senderId),
                0,
                0,
                limit,
                TdApi.SearchMessagesFilterEmpty()
            )
        ).messages.orEmpty().filterNotNull()

    private suspend fun <T : TdApi.Object> read(function: TdApi.Function<T>): T =
        withTimeoutOrNull(REQUEST_TIMEOUT_MS) { request.awaitResponse(function) }
            ?: throw TdRequestError(408, "Recent emoji lookup timed out")

    private companion object {
        /** One slow chat must not hold the whole bounded recovery; the wall-clock budget stops it anyway. */
        const val REQUEST_TIMEOUT_MS = 4_000L
    }
}

/**
 * Rebuilds the local recent-emoji list from the account's own sent messages. Telegram provides no server-side recent
 * emoji list, so this is the only honest way to recover it after a reinstall. The scan is deliberately small: the most
 * recent few chats, one page of own messages per chat and a wall-clock budget. Only emoji and custom emoji IDs leave this class. It never logs or uploads message text.
 */
internal class RecentEmojiRecovery(
    private val source: RecentEmojiSource,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
    private val unixSeconds: () -> Long = { System.currentTimeMillis() / 1_000 },
) {
    suspend fun recover(
        unicodeLimit: Int = DEFAULT_UNICODE_LIMIT,
        customLimit: Int = DEFAULT_CUSTOM_LIMIT,
    ): RecentEmojiHistory = withContext(Dispatchers.IO) {
        if (unicodeLimit <= 0 && customLimit <= 0) return@withContext RecentEmojiHistory()
        val deadline = clock() + TOTAL_BUDGET_MS
        val (me, chatIds) = withTimeoutOrNull(TOTAL_BUDGET_MS) {
            source.meId() to source.chatIds(MAX_CHATS)
        } ?: throw TdRequestError(408, "Recent emoji recovery timed out")
        val cutoff = unixSeconds() - HISTORY_WINDOW_SECONDS
        var succeededChats = 0
        var lastFailure: Exception? = null
        val collected = ArrayList<TdApi.Message>()
        for (chatId in chatIds.take(MAX_CHATS)) {
            currentCoroutineContext().ensureActive()
            val remaining = deadline - clock()
            if (remaining <= 0) {
                lastFailure = lastFailure ?: TdRequestError(408, "Recent emoji recovery timed out")
                break
            }
            var readHistory = false
            val messages = try {
                withTimeoutOrNull(remaining) {
                    if (source.skipChat(chatId)) emptyList()
                    else source.ownMessages(chatId, me, MESSAGES_PER_CHAT).also { readHistory = true }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                lastFailure = failure
                if (failure is TdRequestError && failure.code == 429) break
                continue
            }
            if (messages == null) {
                lastFailure = lastFailure ?: TdRequestError(408, "Recent emoji recovery timed out")
                break
            }
            if (!readHistory) continue // A protected/secret chat did not return any eligible history.
            succeededChats++
            collected += messages.take(MESSAGES_PER_CHAT).filter { it.isEligibleForEmojiRecovery(me, cutoff) }
        }
        if (succeededChats == 0) lastFailure?.let { throw it }
        collected.sortWith(compareByDescending<TdApi.Message> { it.date }.thenByDescending { it.id })
        val unicode = LinkedHashSet<String>()
        val custom = LinkedHashSet<Long>()
        for (message in collected) {
            val extracted = extractRecentEmoji(message.content)
            extracted.unicode.forEach { if (unicode.size < unicodeLimit) unicode.add(it) }
            extracted.customEmojiIds.forEach { if (custom.size < customLimit) custom.add(it) }
            if (unicode.size >= unicodeLimit && custom.size >= customLimit) break
        }
        RecentEmojiHistory(unicode.toList(), custom.toList())
    }

    private companion object {
        /** Recent chats are the best proxy for the user's recent emoji; older chats rarely add something new. */
        const val MAX_CHATS = 10
        const val MESSAGES_PER_CHAT = 50
        const val TOTAL_BUDGET_MS = 8_000L
        const val HISTORY_WINDOW_SECONDS = 30 * 24 * 60 * 60L
        const val DEFAULT_UNICODE_LIMIT = 48
        const val DEFAULT_CUSTOM_LIMIT = 36
    }
}

private fun TdApi.Message.isEligibleForEmojiRecovery(me: Long, cutoff: Long): Boolean =
    isOutgoing && (senderId as? TdApi.MessageSenderUser)?.userId == me && date >= cutoff &&
        canBeSaved && selfDestructType == null && autoDeleteIn <= 0 &&
        forwardInfo == null && importInfo == null && viaBotUserId == 0L && senderBusinessBotUserId == 0L &&
        guestBotCallerId == null && sendingState == null && schedulingState == null

/** Emoji found in one message. */
internal data class ExtractedEmoji(
    val unicode: List<String> = emptyList(),
    val customEmojiIds: List<Long> = emptyList()
) {
    val isEmpty: Boolean get() = unicode.isEmpty() && customEmojiIds.isEmpty()
}

/** The longest list one message may contribute, so a single "emoji wall" cannot fill the recents by itself. */
private const val MAX_EMOJI_PER_MESSAGE = 32

/** Emoji of a message or media caption. Stickers, dice and service messages are not emoji usage. */
internal fun extractRecentEmoji(content: TdApi.MessageContent?): ExtractedEmoji = when (content) {
    is TdApi.MessageText -> extractRecentEmoji(content.text?.text.orEmpty(), content.text?.entities?.toList().orEmpty())
    is TdApi.MessagePhoto -> extractRecentEmoji(content.caption?.text.orEmpty(), content.caption?.entities?.toList().orEmpty())
    is TdApi.MessageVideo -> extractRecentEmoji(content.caption?.text.orEmpty(), content.caption?.entities?.toList().orEmpty())
    is TdApi.MessageAnimation -> extractRecentEmoji(content.caption?.text.orEmpty(), content.caption?.entities?.toList().orEmpty())
    is TdApi.MessageDocument -> extractRecentEmoji(content.caption?.text.orEmpty(), content.caption?.entities?.toList().orEmpty())
    is TdApi.MessageAudio -> extractRecentEmoji(content.caption?.text.orEmpty(), content.caption?.entities?.toList().orEmpty())
    is TdApi.MessageVoiceNote -> extractRecentEmoji(content.caption?.text.orEmpty(), content.caption?.entities?.toList().orEmpty())
    is TdApi.MessageAnimatedEmoji -> {
        val id = (content.animatedEmoji?.sticker?.fullType as? TdApi.StickerFullTypeCustomEmoji)?.customEmojiId ?: 0L
        if (id > 0L) ExtractedEmoji(customEmojiIds = listOf(id))
        else extractRecentEmoji(content.emoji.orEmpty(), emptyList())
    }
    else -> ExtractedEmoji()
}

/**
 * Unicode emoji grapheme clusters of [text] and the custom emoji entities. A custom emoji's fallback glyph is not
 * counted as a Unicode emoji: the entity is the real usage. Offsets are UTF-16, exactly as TDLib sends them.
 */
internal fun extractRecentEmoji(text: String, entities: List<TdApi.TextEntity>): ExtractedEmoji {
    if (text.isEmpty()) return ExtractedEmoji()
    val custom = LinkedHashSet<Long>()
    val customRanges = ArrayList<IntRange>()
    entities.forEach { entity ->
        val type = entity.type
        if (type !is TdApi.TextEntityTypeCustomEmoji) return@forEach
        val id = type.customEmojiId
        if (id > 0L) custom.add(id)
        val start = entity.offset
        val end = (entity.offset + entity.length).coerceAtMost(text.length)
        if (start in 0 until end) customRanges += start until end
    }
    val unicode = LinkedHashSet<String>()
    for (range in emojiClusters(text)) {
        if (customRanges.any { it.first <= range.first && range.last <= it.last }) continue
        unicode.add(text.substring(range.first, range.last + 1))
        if (unicode.size >= MAX_EMOJI_PER_MESSAGE) break
    }
    return ExtractedEmoji(
        unicode = unicode.take(MAX_EMOJI_PER_MESSAGE),
        customEmojiIds = custom.take(MAX_EMOJI_PER_MESSAGE)
    )
}

/**
 * UTF-16 ranges of emoji grapheme clusters. ZWJ sequences, skin tones, flags and keycaps stay one cluster; ASCII
 * digits, # and * count only as the base of a keycap.
 */
internal fun emojiClusters(text: String): List<IntRange> {
    if (text.isEmpty()) return emptyList()
    val iterator = BreakIterator.getCharacterInstance()
    iterator.setText(text)
    val ranges = ArrayList<IntRange>()
    var start = iterator.first()
    var end = iterator.next()
    while (end != BreakIterator.DONE) {
        if (isEmojiCluster(text.substring(start, end))) ranges += start until end
        start = end
        end = iterator.next()
    }
    return ranges
}

private fun isEmojiCluster(cluster: String): Boolean {
    var index = 0
    while (index < cluster.length) {
        val codePoint = Character.codePointAt(cluster, index)
        if ((codePoint > 0x7F && UCharacter.hasBinaryProperty(codePoint, UProperty.EMOJI)) ||
            codePoint == 0xFE0F || codePoint == 0x20E3
        ) return true
        index += Character.charCount(codePoint)
    }
    return false
}