package com.beykus.beygram.ui.screens.playback

import com.beykus.beygram.R
import com.beykus.beygram.data.speech.SpeechLanguage
import com.beykus.beygram.data.speech.SpeechSettings
import com.beykus.beygram.domain.lyrics.LyricWord
import com.beykus.beygram.domain.lyrics.LyricsAttribution
import com.beykus.beygram.domain.lyrics.LyricsDocument
import com.beykus.beygram.domain.lyrics.LyricsLoadState
import com.beykus.beygram.domain.lyrics.LyricsSourceId
import com.beykus.beygram.domain.lyrics.LyricsSyncMode
import com.beykus.beygram.domain.lyrics.LyricsUnavailableReasonV2
import com.beykus.beygram.domain.lyrics.RichLyricLine
import com.beykus.beygram.domain.music.TrackAudioSource
import com.beykus.beygram.domain.music.TrackIdentity
import com.beykus.beygram.domain.music.TrackPrivacyFlags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KineticSpeechOfferTest {
    @Test
    fun permittedYandexNoTextOffersAudioTranscriptionWithoutTheExperimentalGenerateToggle() {
        val offer = kineticSpeechOffer(
            track = track(),
            lyrics = noText(),
            settings = settings(generateLyrics = false),
            analysisAllowed = true,
            hasCompatibleModel = true,
        )

        assertEquals(R.string.bg_speech_lyrics_transcribe_audio, offer?.label)
        assertTrue(offer?.missingNoText == true)
        assertNull(offer?.original)
    }

    @Test
    fun localNoTextStillRespectsTheExperimentalGenerateToggle() {
        val local = track(source = TrackAudioSource.LocalFile)
        assertNull(kineticSpeechOffer(local, noText(), settings(), analysisAllowed = true, hasCompatibleModel = true))
        assertEquals(
            R.string.bg_speech_lyrics_transcribe_audio,
            kineticSpeechOffer(
                local, noText(), settings(generateLyrics = true), analysisAllowed = true, hasCompatibleModel = true,
            )?.label,
        )
    }

    @Test
    fun yandexTrackWithOfficialLyricsKeepsThemAndOffersNoLocalAction() {
        val offer = kineticSpeechOffer(
            track = track(),
            lyrics = LyricsLoadState.Ready(document()),
            settings = settings(verifyLyrics = true, alignLyrics = true, generateLyrics = true),
            analysisAllowed = true,
            hasCompatibleModel = true,
        )

        assertNull(offer)
    }

    @Test
    fun deniedAnalysisOrMissingModelNeverOffersTheAction() {
        assertNull(
            kineticSpeechOffer(
                track = track(),
                lyrics = noText(),
                settings = settings(),
                analysisAllowed = false,
                hasCompatibleModel = true,
            ),
        )
        assertNull(
            kineticSpeechOffer(
                track = track(),
                lyrics = noText(),
                settings = settings(),
                analysisAllowed = true,
                hasCompatibleModel = false,
            ),
        )
    }

    @Test
    fun localTrackKeepsTheExistingVerifyPathOnlyWhenItIsEnabled() {
        assertNull(
            kineticSpeechOffer(
                track = track(source = TrackAudioSource.LocalFile),
                lyrics = LyricsLoadState.Ready(document()),
                settings = settings(verifyLyrics = false),
                analysisAllowed = true,
                hasCompatibleModel = true,
            ),
        )
        val offer = kineticSpeechOffer(
            track = track(source = TrackAudioSource.LocalFile),
            lyrics = LyricsLoadState.Ready(document()),
            settings = settings(verifyLyrics = true),
            analysisAllowed = true,
            hasCompatibleModel = true,
        )
        assertEquals(R.string.bg_speech_lyrics_verify, offer?.label)
        assertFalse(offer?.missingNoText == true)
    }

    private fun noText() = LyricsLoadState.Unavailable(LyricsUnavailableReasonV2.NoText)

    private fun settings(
        verifyLyrics: Boolean = false,
        alignLyrics: Boolean = false,
        generateLyrics: Boolean = false,
    ) = SpeechSettings(
        enabled = true,
        unmeteredOnly = true,
        language = SpeechLanguage("fixture-model", "en"),
        generateLyrics = generateLyrics,
        verifyLyrics = verifyLyrics,
        alignLyrics = alignLyrics,
    )

    private fun document() = LyricsDocument(
        syncMode = LyricsSyncMode.WordSynced,
        lines = listOf(
            RichLyricLine(
                startMs = 1_000L,
                endMs = 2_000L,
                text = "Official line",
                words = listOf(
                    LyricWord(1_000L, 1_400L, 0, 8),
                    LyricWord(1_500L, 2_000L, 9, 13),
                ),
            ),
        ),
        plainText = "Official line",
        attribution = LyricsAttribution(LyricsSourceId.YandexMusic, "Yandex Music"),
    )

    private fun track(source: TrackAudioSource = TrackAudioSource.YandexMusic) = TrackIdentity(
        playbackKey = if (source == TrackAudioSource.YandexMusic) "ym:fixture-track" else "local|fixture-track",
        accountId = "synthetic-account",
        audioSource = source,
        providerTrackId = if (source == TrackAudioSource.YandexMusic) "fixture-track" else null,
        title = "Synthetic track",
        artist = "Fixture artist",
        album = "Fixture album",
        durationMs = 120_000,
        localFilePath = "/cache/fixture.audio",
        privacy = TrackPrivacyFlags(
            systemPrivate = false,
            protectedChat = false,
            isRestrictedCatalog = source == TrackAudioSource.YandexMusic,
        ),
    )
}
