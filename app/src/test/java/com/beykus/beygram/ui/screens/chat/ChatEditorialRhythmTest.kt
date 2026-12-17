package com.beykus.beygram.ui.screens.chat

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.beykus.beygram.domain.UiText
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.MessageMedia
import com.beykus.beygram.domain.model.MessageReply
import com.beykus.beygram.domain.model.MessageSendState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatEditorialRhythmTest {
    private val first = ChatMessage(100L, 7L, "Here is the draft.", "10:14", false, 1_000L, senderId = 42L)
    private val second = first.copy(id = 101L, dateSeconds = 1_051L, text = "One more thing:")

    @Test
    fun nearbyOrdinaryMessagesKeepTheirOwnKeysButReadAsOneTurn() {
        assertTrue(chatEditorialSameTurn(second, first))
        assertTrue(chatEditorialSameTurn(second.copy(isOutgoing = true), first.copy(isOutgoing = true)))
        assertFalse(chatEditorialSameTurn(first, second))
        assertFalse(chatEditorialSameTurn(second.copy(dateSeconds = first.dateSeconds + 91), first))
        assertEquals(ChatEditorialCadence.SameTurn, chatEditorialCadence(second, first, boundary = false))
        assertEquals(ChatEditorialCadence.Neutral, chatEditorialCadence(second, first, boundary = true))
        assertEquals(ChatEditorialCadence.NewSpeaker, chatEditorialCadence(second.copy(senderId = 43L), first, boundary = false))
        assertEquals(ChatEditorialCadence.Neutral, chatEditorialCadence(second.copy(senderId = 43L), first, boundary = true))
        assertEquals(ChatEditorialCadence.Neutral, chatEditorialCadence(second.copy(senderId = 0L), first, boundary = false))
        assertEquals(ChatEditorialCadence.Neutral, chatEditorialCadence(second.copy(forumTopicId = 17L), first, boundary = false))
        assertEquals(ChatEditorialCadence.Neutral, chatEditorialCadence(second.copy(effectId = 15L), first, boundary = false))
        listOf(4.dp, 8.dp, 12.dp).forEach { base ->
            assertTrue(chatEditorialGap(base, ChatEditorialCadence.SameTurn) < base)
            assertEquals(base, chatEditorialGap(base, ChatEditorialCadence.Neutral))
            assertTrue(chatEditorialGap(base, ChatEditorialCadence.NewSpeaker) > base)
        }
        assertEquals(2.dp, chatEditorialGap(4.dp, ChatEditorialCadence.SameTurn))
        assertEquals(12.dp, chatEditorialGap(8.dp, ChatEditorialCadence.NewSpeaker))
        assertEquals(17.dp, chatEditorialGap(12.dp, ChatEditorialCadence.NewSpeaker))
    }

    @Test
    fun visualTurnNeverConnectsDifferentAuthorsTopicsOrAttachmentStates() {
        val specialMessages = listOf(
            second.copy(senderId = 43L),
            second.copy(chatId = 8L),
            second.copy(forumTopicId = 17L),
            second.copy(messageThreadId = 25L),
            second.copy(isOutgoing = true),
            second.copy(senderChatId = -10L),
            second.copy(serviceText = "service event"),
            second.copy(reply = MessageReply(7L, 100L, UiText.Raw("quoted context"))),
            second.copy(media = MessageMedia(MediaKind.Photo, 82)),
            second.copy(isForwarded = true),
            second.copy(sendState = MessageSendState.Sending),
            second.copy(isPinned = true),
        )
        specialMessages.forEach { assertFalse(chatEditorialSameTurn(it, first)) }
        assertFalse(chatEditorialSameTurn(second.copy(senderId = 0L), first.copy(senderId = 0L)))
    }

    @Test
    fun subduedMetadataStaysReadableOnLightDarkAndAmoledAndPreservesValidAccents() {
        val cases = listOf(
            Triple(Color(0xFFAAA5AD), Color(0xFF221D26), Color(0xFFFFF8FA)),
            Triple(Color(0xFF6D6580), Color(0xFFF3EDF8), Color(0xFF2D233A)),
            Triple(Color(0xFF555555), Color(0xFFF3EFEA), Color.Black)
        )
        cases.forEach { (preferred, primary, surface) ->
            val corrected = chatEditorialLegibleColor(preferred, primary, surface, 4.5f)
            assertTrue(nominalContrast(corrected, surface) >= 4.5f)
            assertEquals(primary, chatEditorialLegibleColor(primary, preferred, surface, 4.5f))
        }
    }

    @Test
    fun unreadInkKeepsTextContrastOnAnOpaqueThemeBackingWithoutConsultingWallpaper() {
        val themes = listOf(
            Triple(Color(0xFF6A4FDC), Color(0xFF1E1B18), Color(0xD0FCFAF9)),
            Triple(Color(0xFF7F69C0), Color(0xFFF3EDF8), Color(0x882C223A)),
            Triple(Color(0xFF5E4A99), Color(0xFFF3EFEA), Color(0x00000000))
        )
        themes.forEach { (accent, primary, surface) ->
            val (ink, backing) = chatUnreadLabelColors(accent, primary, surface)
            assertEquals(surface.copy(alpha = 1f), backing)
            assertTrue(nominalContrast(ink, backing) >= 4.5f)
            if (nominalContrast(accent, backing) >= 4.5f) assertEquals(accent, ink)
        }
    }

    private fun nominalContrast(fg: Color, bg: Color): Float {
        val a = fg.compositeOver(bg).luminance()
        val b = bg.luminance()
        return (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
    }
}
