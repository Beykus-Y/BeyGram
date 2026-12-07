package com.beykus.beygram.domain.lyrics

import com.beykus.beygram.domain.music.TrackAudioSource
import com.beykus.beygram.domain.music.TrackIdentity
import com.beykus.beygram.domain.music.TrackPrivacyFlags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YandexLocalAnalysisPolicyTest {
    @Test
    fun defaultCatalogHasNoBlanketAnalysisGrantAndKeepsExportBlocked() {
        val track = track()
        val policy = lyricsAudioUsePolicy(
            track = track,
            hasLocalAudio = true,
            yandexAnalysisConfirmed = YandexLocalAnalysisPolicy.allows(track),
        )

        assertFalse(YandexLocalAnalysisPolicy.allows(track))
        assertEquals(LyricsAnalysisBlockReason.ProviderPolicyUnconfirmed, policy.analysisBlock)
        assertEquals(LyricsExportBlockReason.RestrictedCatalog, policy.exportBlock)
    }

    @Test
    fun explicitTrackGrantAllowsAnalysisButStillBlocksExport() {
        val track = track()
        val granted = YandexLocalAnalysisPolicy.allowsTrack(track.providerTrackId, setOf("fixture-track"))
        val policy = lyricsAudioUsePolicy(
            track = track,
            hasLocalAudio = true,
            yandexAnalysisConfirmed = granted,
        )

        assertTrue(granted)
        assertTrue(policy.canAnalyzeLocally)
        assertEquals(LyricsExportBlockReason.RestrictedCatalog, policy.exportBlock)
        assertFalse(policy.canExportDisplayedLyrics)
    }

    @Test
    fun grantIsBoundToTheExactProviderTrackAndSource() {
        val grantedIds = setOf("fixture-track")

        assertTrue(YandexLocalAnalysisPolicy.allowsTrack("fixture-track", grantedIds))
        assertTrue("album suffix does not change the track grant", YandexLocalAnalysisPolicy.allowsTrack("fixture-track:42", grantedIds))
        assertFalse(YandexLocalAnalysisPolicy.allowsTrack("another-track", grantedIds))
        assertFalse(YandexLocalAnalysisPolicy.allowsTrack(null, grantedIds))
        assertFalse(YandexLocalAnalysisPolicy.allowsTrack("  ", grantedIds))
        assertFalse(YandexLocalAnalysisPolicy.allows(track(source = TrackAudioSource.LocalFile)))
        assertFalse(YandexLocalAnalysisPolicy.allows(track(source = TrackAudioSource.Telegram)))
    }

    @Test
    fun grantDoesNotBypassPrivacyOrACompletedFileRequirement() {
        val privateTrack = track(systemPrivate = true)
        val privatePolicy = lyricsAudioUsePolicy(
            track = privateTrack,
            hasLocalAudio = true,
            yandexAnalysisConfirmed = true,
        )
        assertEquals(LyricsAnalysisBlockReason.PrivateMedia, privatePolicy.analysisBlock)

        val unknownPrivacy = track(protectedChat = null)
        val unknownPolicy = lyricsAudioUsePolicy(
            track = unknownPrivacy,
            hasLocalAudio = true,
            yandexAnalysisConfirmed = true,
        )
        assertEquals(LyricsAnalysisBlockReason.UnknownPrivacy, unknownPolicy.analysisBlock)

        val noCompletedFile = lyricsAudioUsePolicy(
            track = track(path = null),
            hasLocalAudio = false,
            yandexAnalysisConfirmed = true,
        )
        assertEquals(LyricsAnalysisBlockReason.LocalAudioUnavailable, noCompletedFile.analysisBlock)
    }

    private fun track(
        source: TrackAudioSource = TrackAudioSource.YandexMusic,
        systemPrivate: Boolean = false,
        protectedChat: Boolean? = false,
        path: String? = "/cache/fixture.audio",
    ) = TrackIdentity(
        playbackKey = if (source == TrackAudioSource.YandexMusic) "ym:fixture-track" else "local|fixture",
        accountId = "synthetic-account",
        audioSource = source,
        providerTrackId = if (source == TrackAudioSource.YandexMusic) "fixture-track" else null,
        title = "Synthetic track",
        artist = "Fixture artist",
        album = "Fixture album",
        durationMs = 120_000,
        localFilePath = path,
        privacy = TrackPrivacyFlags(
            systemPrivate = systemPrivate,
            protectedChat = protectedChat,
            isRestrictedCatalog = source == TrackAudioSource.YandexMusic,
        ),
    )
}
