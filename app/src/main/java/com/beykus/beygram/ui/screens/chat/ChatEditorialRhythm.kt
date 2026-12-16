package com.beykus.beygram.ui.screens.chat

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.MessageSendState
import com.beykus.beygram.ui.theme.contrastRatio

/**
 * Visual cadence only. No grouping/merging of lazy rows or targets: record IDs, actions and
 * semantics remain independent, including for adjacent messages in the same spoken turn.
 */
internal fun chatEditorialSameTurn(newer: ChatMessage, older: ChatMessage): Boolean {
    if (!newer.isEditorialText() || !older.isEditorialText() ||
        newer.chatId != older.chatId || newer.forumTopicId != older.forumTopicId ||
        newer.messageThreadId != older.messageThreadId || newer.isOutgoing != older.isOutgoing ||
        newer.senderId != older.senderId || (!newer.isOutgoing && newer.senderId <= 0L) ||
        older.dateSeconds <= 0L || newer.dateSeconds < older.dateSeconds
    ) return false
    return newer.dateSeconds - older.dateSeconds <= 90L
}

private fun ChatMessage.isEditorialText(): Boolean =
    text.isNotBlank() && sendState == MessageSendState.Sent && media == null && mediaAlbumId == 0L &&
        expiredMediaKind == null && special == null && reply == null && serviceText == null &&
        inlineKeyboard.isEmpty() && linkPreview == null && !isForwarded && !isChannelPost &&
        !isPinned && !isEphemeral && selfDestruct == null && memory == null && senderChatId == 0L

/** Existing density applies to every independent turn, and proportionally within a plain turn. */
internal fun chatEditorialGap(base: Dp, sameTurn: Boolean): Dp =
    if (!sameTurn) base else (base * 0.4f).coerceAtLeast(2.dp).coerceAtMost(base)

/** Resolve only low-contrast legacy roles; keep the exact brand token when it already reads. */
internal fun chatEditorialLegibleColor(preferred: Color, foreground: Color, surface: Color, minimum: Float): Color {
    val opaqueSurface = surface.copy(alpha = 1f)
    fun contrast(color: Color): Float = contrastRatio(color.compositeOver(opaqueSurface), opaqueSurface)
    if (contrast(preferred) >= minimum) return preferred
    val fallback = if (contrast(foreground) >= minimum) foreground else
        if (contrast(Color.Black) >= contrast(Color.White)) Color.Black else Color.White
    var low = 0f
    var high = 1f
    // Find the least colour correction towards the same theme's main foreground.
    repeat(8) {
        val middle = (low + high) / 2f
        if (contrast(lerp(preferred, fallback, middle)) >= minimum) high = middle else low = middle
    }
    return lerp(preferred, fallback, high)
}
