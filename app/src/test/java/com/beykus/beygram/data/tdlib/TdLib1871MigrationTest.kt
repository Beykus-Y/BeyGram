package com.beykus.beygram.data.tdlib

import com.beykus.beygram.domain.model.GroupAdministratorRights
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.MessageSendOptions
import com.beykus.beygram.domain.model.MessageTextEntity
import com.beykus.beygram.domain.model.OutgoingMedia
import com.beykus.beygram.domain.model.TextStyleKind
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TdLib1871MigrationTest {

    @Test
    fun `video note and voice note wrap nested input objects and keep self destruct`() {
        val selfDestruct = TdApi.MessageSelfDestructTypeTimer(15)
        val videoNote = OutgoingMedia(
            kind = MediaKind.VideoNote,
            path = "/tmp/circle.mp4",
            fileName = "circle.mp4",
            mimeType = "video/mp4",
            width = 384,
            height = 384,
            durationSeconds = 12,
            thumbnailPath = "/tmp/thumb.jpg",
            thumbnailWidth = 128,
            thumbnailHeight = 128
        ).toInputContent("", selfDestructType = selfDestruct) as TdApi.InputMessageVideoNote

        assertEquals(12, videoNote.videoNote.duration)
        assertEquals(384, videoNote.videoNote.length)
        assertEquals("/tmp/circle.mp4", (videoNote.videoNote.videoNote as TdApi.InputFileLocal).path)
        assertEquals("/tmp/thumb.jpg", (videoNote.videoNote.thumbnail?.thumbnail as TdApi.InputFileLocal).path)
        assertEquals(selfDestruct, videoNote.selfDestructType)

        val waveform = byteArrayOf(1, 2, 3, 4)
        val voice = OutgoingMedia(
            kind = MediaKind.Voice,
            path = "/tmp/voice.ogg",
            fileName = "voice.ogg",
            mimeType = "audio/ogg",
            durationSeconds = 9,
            waveform = waveform
        ).toInputContent("note", selfDestructType = selfDestruct) as TdApi.InputMessageVoiceNote

        assertEquals(9, voice.voiceNote.duration)
        assertArrayEquals(waveform, voice.voiceNote.waveform)
        assertEquals("note", voice.caption.text)
        assertEquals(selfDestruct, voice.selfDestructType)
    }

    @Test
    fun `input text quote keeps entities and position with empty richTexts`() {
        val options = MessageSendOptions(
            replyQuote = "hello world",
            replyQuoteEntities = listOf(MessageTextEntity(0, 5, TextStyleKind.Bold)),
            replyQuotePosition = 3
        )
        val quote = options.toInputTextQuote()!!
        assertEquals("hello world", quote.text.text)
        assertEquals(1, quote.text.entities.size)
        assertEquals(3, quote.position)
        assertNotNull(quote.richTexts)
        assertEquals(0, quote.richTexts.size)
    }

    @Test
    fun `administrator rights round-trip preserves canSendWelcomeMessages`() {
        val rights = GroupAdministratorRights(
            canManageChat = true,
            canSendWelcomeMessages = true,
            isAnonymous = true
        )
        val td = rights.toTdAdministratorRights()
        assertTrue(td.canManageChat)
        assertTrue(td.canSendWelcomeMessages)
        assertTrue(td.isAnonymous)
        assertEquals(rights, td.toGroupAdministratorRights())
    }

    @Test
    fun `unknown message content maps safely to null gift content`() {
        val unknownContent = TdApi.MessageUnsupported()
        assertNull(giftChatContent(unknownContent))
    }
}
