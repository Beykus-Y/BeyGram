package com.beykus.beygram.ui.screens.music

import com.beykus.beygram.data.music.PlaylistTrack
import com.beykus.beygram.data.music.provider.MusicProviderAccount
import com.beykus.beygram.data.music.provider.MusicProviderState
import com.beykus.beygram.data.yandex.YandexAccountIdentity
import com.beykus.beygram.playback.PlaybackOrigin
import org.junit.Assert.*
import org.junit.Test

class SimpleMusicDiscoveryTest {
    private fun recording(id: Long, title: String, artist: String) = SimpleRecording.Telegram(
        PlaylistTrack(id.toString(), title, artist, "", 180, PlaybackOrigin(2, id, "fixture"), id),
    )

    @Test fun onlyDistinctUnheardRecordingsByKnownArtistsAreSuggested() {
        val existing = recording(1, "First song", "Mira Vale")
        val duplicate = recording(2, "first song", "MIRA VALE")
        val heard = recording(3, "Already heard", "Mira Vale")
        val suggestion = recording(4, "Half Awake", "  Mira Vale ")
        val duplicateSuggestion = recording(5, "Half awake", "Mira Vale")
        val unknown = recording(6, "Other track", "Mira Vale Remix")
        val another = recording(7, "New Morning", "Mira Vale")
        val second = recording(8, "Second Match", "Mira Vale")
        val overLimit = recording(9, "Third Match", "Mira Vale")
        val offered = listOf(existing, duplicate, heard, suggestion, duplicateSuggestion, unknown, another, second, overLimit)
        assertEquals(listOf(another, second),
            simpleKnownArtistPicks(offered, listOf(existing.track), setOf(heard.id), listOf(existing)))
    }

    @Test fun aTrackCannotRecommendItselfFromTheFavoritesSnapshot() {
        val lone = recording(1, "First song", "Single artist")
        assertTrue(simpleKnownArtistPicks(listOf(lone), listOf(lone.track), emptySet(), emptyList()).isEmpty())
        assertTrue(simpleKnownArtistPicks(listOf(lone), emptyList(), emptySet(), emptyList()).isEmpty())
    }

    @Test fun waveRequiresMatchingSignedInSubscriptionAndKeepsThatGeneration() {
        val login = YandexAccountIdentity("current", 5)
        fun signedIn(uid: String, plus: Boolean) = MusicProviderState.SignedIn(MusicProviderAccount(uid, "Fixture", plus))
        assertEquals(login, simpleWaveAccess(login, signedIn("current", true)))
        assertNull(simpleWaveAccess(login, signedIn("other", true)))
        assertNull(simpleWaveAccess(login, signedIn("current", false)))
        assertNull(simpleWaveAccess(login, MusicProviderState.SignedOut))
        assertNull(simpleWaveAccess(null, signedIn("current", true)))
        assertNotEquals(login, simpleWaveAccess(login.copy(generation = 6), signedIn("current", true)))
    }
}
