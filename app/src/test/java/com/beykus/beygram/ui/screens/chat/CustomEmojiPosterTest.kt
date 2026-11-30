package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.domain.model.CustomEmoji
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CustomEmojiPosterTest {
    @Test
    fun webmEmojiWithThumbnailIsDrawnAsThatThumbnail() {
        val emoji = CustomEmoji(1L, 10, "🙂", WEBM_MIME, thumbnailFileId = 20)

        assertEquals(20, webmEmojiPosterFileId(emoji))
    }

    @Test
    fun webmEmojiWithoutThumbnailHasNoPoster() {
        val emoji = CustomEmoji(1L, 10, "🙂", WEBM_MIME, thumbnailFileId = null)

        assertNull(webmEmojiPosterFileId(emoji))
    }

    @Test
    fun otherFormatsNeverUseThePosterPath() {
        assertNull(webmEmojiPosterFileId(CustomEmoji(1L, 10, "🙂", WEBP_MIME, thumbnailFileId = 20)))
        assertNull(webmEmojiPosterFileId(CustomEmoji(1L, 10, "🙂", TGS_MIME, thumbnailFileId = 20)))
    }
}
