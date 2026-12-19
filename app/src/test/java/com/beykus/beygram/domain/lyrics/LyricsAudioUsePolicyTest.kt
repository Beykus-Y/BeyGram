package com.beykus.beygram.domain.lyrics

import com.beykus.beygram.domain.music.TrackAudioSource
import com.beykus.beygram.domain.music.TrackIdentity
import com.beykus.beygram.domain.music.TrackPrivacyFlags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsAudioUsePolicyTest {
    private fun track(
        source: TrackAudioSource = TrackAudioSource.YandexMusic,
        privateMedia: Boolean = false,
        protectedChat: Boolean? = false,
        restricted: Boolean = false,
        path: String? = "/cache/fixture.audio",
    ) = TrackIdentity(
        playbackKey = if (source == TrackAudioSource.YandexMusic) "ym:fixture" else "local|fixture",
        accountId = "synthetic-account",
        audioSource = source,
        providerTrackId = if (source == TrackAudioSource.YandexMusic) "fixture" else null,
        title = "Synthetic track",
        artist = "Fixture artist",
        album = "Fixture album",
        durationMs = 120_000,
        localFilePath = path,
        privacy = TrackPrivacyFlags(
            systemPrivate = privateMedia,
            protectedChat = protectedChat,
            isRestrictedCatalog = restricted,
        ),
    )

    @Test
    fun localYandexAnalysisIsEnabledByDefaultAndExportStaysIndependent() {
        val policy = lyricsAudioUsePolicy(track(), hasLocalAudio = true)

        assertTrue("local recognition is enabled for Yandex Music", policy.canAnalyzeLocally)
        assertTrue("analysis and export are independent", policy.canExportDisplayedLyrics)
    }

    @Test
    fun unconfirmedYandexPolicyStillBlocksAnalysis() {
        val policy = lyricsAudioUsePolicy(track(), hasLocalAudio = true, yandexAnalysisConfirmed = false)

        assertEquals(LyricsAnalysisBlockReason.ProviderPolicyUnconfirmed, policy.analysisBlock)
        assertFalse(policy.canAnalyzeLocally)
    }

    @Test
    fun confirmedLocalAnalysisCanStillForbidExportForRestrictedCatalog() {
        val policy = lyricsAudioUsePolicy(
            track(restricted = true),
            hasLocalAudio = true,
            yandexAnalysisConfirmed = true,
        )

        assertTrue(policy.canAnalyzeLocally)
        assertEquals(LyricsExportBlockReason.RestrictedCatalog, policy.exportBlock)
        assertFalse(policy.canExportDisplayedLyrics)
    }

    @Test
    fun yandexAuthorizationStillRequiresTheLocallyAvailableAudio() {
        val policy = lyricsAudioUsePolicy(
            track(path = null),
            hasLocalAudio = false,
            yandexAnalysisConfirmed = true,
        )
        assertEquals(LyricsAnalysisBlockReason.LocalAudioUnavailable, policy.analysisBlock)
    }

    @Test
    fun privateOrUnknownPrivacyBlocksBothUsesEvenWhenSourceIsConfirmed() {
        val privatePolicy = lyricsAudioUsePolicy(
            track(privateMedia = true, restricted = true),
            hasLocalAudio = true,
            yandexAnalysisConfirmed = true,
        )
        assertEquals(LyricsAnalysisBlockReason.PrivateMedia, privatePolicy.analysisBlock)
        assertEquals(LyricsExportBlockReason.PrivateMedia, privatePolicy.exportBlock)

        val unknownPolicy = lyricsAudioUsePolicy(
            track(protectedChat = null),
            hasLocalAudio = true,
            yandexAnalysisConfirmed = true,
        )
        assertEquals(LyricsAnalysisBlockReason.UnknownPrivacy, unknownPolicy.analysisBlock)
        assertEquals(LyricsExportBlockReason.UnknownPrivacy, unknownPolicy.exportBlock)
    }

    @Test
    fun nonProviderRestrictedCatalogDoesNotPassLocalAnalysisOrExport() {
        val policy = lyricsAudioUsePolicy(
            track(source = TrackAudioSource.LocalFile, restricted = true),
            hasLocalAudio = true,
        )
        assertEquals(LyricsAnalysisBlockReason.RestrictedCatalog, policy.analysisBlock)
        assertEquals(LyricsExportBlockReason.RestrictedCatalog, policy.exportBlock)
    }
}
