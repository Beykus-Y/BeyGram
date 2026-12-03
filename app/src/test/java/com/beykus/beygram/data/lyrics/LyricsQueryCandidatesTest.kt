package com.beykus.beygram.data.lyrics

import com.beykus.beygram.domain.music.TrackAudioSource
import com.beykus.beygram.domain.music.TrackIdentity
import com.beykus.beygram.domain.music.TrackPrivacyFlags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsQueryCandidatesTest {
    private fun identity(artist: String, title: String, path: String? = null) = TrackIdentity(
        playbackKey = "track", accountId = "account", audioSource = TrackAudioSource.Telegram,
        providerTrackId = null, artist = artist, title = title, album = "", durationMs = 0,
        localFilePath = path, privacy = TrackPrivacyFlags(false, false, false),
    )

    @Test fun generatesIssueExamplesWithoutDuplicates() {
        val examples = listOf(
            identity("@music_channel", "The Weeknd Blinding Lights (Slowed)") to ("The Weeknd" to "Blinding Lights"),
            identity("", "Eminem - Mockingbird.mp3") to ("Eminem" to "Mockingbird"),
            identity("", "Mockingbird — Eminem.mp3") to ("Eminem" to "Mockingbird"),
            identity("", "Eminem Mockingbird") to ("Mockingbird" to "Eminem"),
            identity("@wrong", "unknown", "/music/Artist - Title.mp3") to ("Artist" to "Title"),
            identity("Artist", "Song (Speed Up + Reverb)") to ("Artist" to "Song"),
            identity("Title", "Artist") to ("Artist" to "Title"),
        )
        for ((input, expected) in examples) {
            val pairs = LyricsQueryCandidates.generate(input).map { it.artist to it.title }
            assertTrue("missing $expected", expected in pairs)
            assertEquals(pairs.size, pairs.map { it.first.lowercase() to it.second.lowercase() }.distinct().size)
        }
    }
    @Test fun stripsPrivateTokensAndAvoidsTitleOnlyWithKnownArtist() {
        val input = identity("Artist", "Song @private_channel https://t.me/private")
        val candidates = LyricsQueryCandidates.generate(input)
        assertTrue(candidates.all { '@' !in it.artist && '@' !in it.title && "t.me" !in it.title })
        assertTrue(candidates.none { it.artist.isBlank() })
    }

    @Test fun normalizesUnicodeDashesAndBareVersionSuffix() {
        val pairs = LyricsQueryCandidates.generate(identity("Artist", "Song ‑ Slowed + Reverb"))
            .map { it.artist to it.title }
        assertTrue(("Artist" to "Song") in pairs)
    }

}
