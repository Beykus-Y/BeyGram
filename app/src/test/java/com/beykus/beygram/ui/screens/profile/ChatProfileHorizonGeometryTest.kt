package com.beykus.beygram.ui.screens.profile

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatProfileHorizonGeometryTest {
    @Test
    fun frameUsesDetailWidthAndReturnsArtworkShorterThanItsAvatar() {
        val compact = chatProfileHorizonGeometry(320.dp, 1f)
        val regular = chatProfileHorizonGeometry(360.dp, 1f)
        val wide = chatProfileHorizonGeometry(600.dp, 1f)
        val largeText = chatProfileHorizonGeometry(600.dp, 2f)
        assertEquals(88.dp, compact.avatar)
        assertEquals(92.dp, regular.avatar)
        assertEquals(96.dp, wide.avatar)
        assertEquals(compact, largeText)
        listOf(compact, regular, wide).forEach {
            assertTrue(it.artworkHeight <= it.avatar)
            assertTrue(it.sideInset >= 12.dp)
        }
    }

    @Test
    fun shortAfterInsetsSelectsCompactAttachmentChromeAndTheShortestCover() {
        assertTrue(compactChatProfileAttachments(479.dp))
        assertFalse(compactChatProfileAttachments(480.dp))
        assertFalse(compactChatProfileAttachments(null))
        val short = chatProfileHorizonGeometry(600.dp, 1f, 450.dp)
        val tall = chatProfileHorizonGeometry(600.dp, 1f, 600.dp)
        assertTrue(short.artworkHeight < tall.artworkHeight)
        assertEquals(88.dp, short.avatar)
    }

    @Test
    fun coverNeverOverridesUnknownProtectedSettingsOwnOrExperimentalPhotoScenes() {
        assertTrue(useChatProfileHorizon(true, false, own = false, photoScene = false))
        assertFalse(useChatProfileHorizon(true, true, own = false, photoScene = false))
        assertFalse(useChatProfileHorizon(true, null, own = false, photoScene = false))
        assertFalse(useChatProfileHorizon(true, false, own = true, photoScene = false))
        assertFalse(useChatProfileHorizon(true, false, own = false, photoScene = true))
        assertFalse(useChatProfileHorizon(false, false, own = false, photoScene = false))
    }
}
