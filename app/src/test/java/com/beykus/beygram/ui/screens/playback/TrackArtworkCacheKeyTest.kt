package com.beykus.beygram.ui.screens.playback

import com.beykus.beygram.data.music.provider.ProviderCovers
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TrackArtworkCacheKeyTest {
    private val cover = File("/data/thumbs/cover.jpg")
    private val audio = File("/data/music/song.mp3")

    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test fun noSourcesHaveNoCacheKey() {
        assertNull(artworkCacheKey(null, null))
    }

    @Test fun audioArrivingAfterAMissedCoverChangesTheKey() {
        // A cover that does not decode caches a miss; the audio file downloaded later must still be tried.
        assertNotEquals(artworkCacheKey(cover, null), artworkCacheKey(cover, audio))
    }

    @Test fun coverAloneAndAudioAloneAreDistinct() {
        assertNotEquals(artworkCacheKey(cover, null), artworkCacheKey(null, audio))
    }

    @Test fun providerCoverWarmLruTouchDoesNotChangeDecodeIdentity() {
        val bytes = "same cover bytes".toByteArray()
        val file = providerCacheDirectory().resolve(ProviderCovers.contentFileName("a".repeat(40), bytes))
        file.writeBytes(bytes)
        val before = artworkCacheKey(file, null)

        val originalMtime = file.lastModified()
        assertTrue(file.setLastModified(originalMtime + 60_000L))
        assertNotEquals(originalMtime, file.lastModified())

        assertEquals(before, artworkCacheKey(file, null))
    }

    @Test fun replacementProviderCoverBytesUseANewDecodeIdentity() {
        val urlKey = "a".repeat(40)
        val oldBytes = "old cover bytes".toByteArray()
        val newBytes = "new cover bytes".toByteArray()
        assertEquals(oldBytes.size, newBytes.size)
        val directory = providerCacheDirectory()
        val oldFile = directory.resolve(ProviderCovers.contentFileName(urlKey, oldBytes))
        val newFile = directory.resolve(ProviderCovers.contentFileName(urlKey, newBytes))
        oldFile.writeBytes(oldBytes)
        newFile.writeBytes(newBytes)

        assertNotEquals(artworkCacheKey(oldFile, null), artworkCacheKey(newFile, null))
    }

    private fun providerCacheDirectory(): File =
        File(temporaryFolder.root, "provider-covers").apply { mkdirs() }
}
