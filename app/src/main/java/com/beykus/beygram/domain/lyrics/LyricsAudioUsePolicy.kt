package com.beykus.beygram.domain.lyrics

import com.beykus.beygram.domain.music.TrackAudioSource
import com.beykus.beygram.domain.music.TrackIdentity

/** Why BG Lyrics cannot inspect the audio locally. A reason is kept separate from speech/model readiness. */
internal enum class LyricsAnalysisBlockReason {
    PrivateMedia,
    ProtectedContent,
    UnknownPrivacy,
    RestrictedCatalog,
    ProviderPolicyUnconfirmed,
    LocalAudioUnavailable,
}

/** Why a displayed lyric line cannot be copied out of the app. */
internal enum class LyricsExportBlockReason {
    PrivateMedia,
    ProtectedContent,
    UnknownPrivacy,
    RestrictedCatalog,
}

internal data class LyricsAudioUsePolicy(
    val analysisBlock: LyricsAnalysisBlockReason?,
    val exportBlock: LyricsExportBlockReason?,
) {
    val canAnalyzeLocally: Boolean get() = analysisBlock == null
    val canExportDisplayedLyrics: Boolean get() = exportBlock == null
}

/**
 * Local audio analysis and lyric export are independent permissions. In particular, a readable playback path is not
 * evidence that a provider authorizes analysis. Local speech analysis of Yandex Music tracks is enabled by the
 * product owner: the downloaded copy is analyzed on the device only and nothing is sent to a server. The
 * [yandexAnalysisConfirmed] parameter stays as a seam for callers and tests that need the stricter rule.
 */
internal fun lyricsAudioUsePolicy(
    track: TrackIdentity,
    hasLocalAudio: Boolean,
    yandexAnalysisConfirmed: Boolean = true,
): LyricsAudioUsePolicy {
    val privacyBlock = when {
        track.privacy.systemPrivate -> LyricsAnalysisBlockReason.PrivateMedia
        track.privacy.protectedChat == true -> LyricsAnalysisBlockReason.ProtectedContent
        track.privacy.protectedChat == null -> LyricsAnalysisBlockReason.UnknownPrivacy
        else -> null
    }
    val analysisBlock = privacyBlock ?: when {
        track.audioSource == TrackAudioSource.YandexMusic && !yandexAnalysisConfirmed ->
            LyricsAnalysisBlockReason.ProviderPolicyUnconfirmed
        track.audioSource == TrackAudioSource.Unknown ->
            LyricsAnalysisBlockReason.ProviderPolicyUnconfirmed
        track.audioSource != TrackAudioSource.YandexMusic && track.privacy.isRestrictedCatalog ->
            LyricsAnalysisBlockReason.RestrictedCatalog
        !hasLocalAudio -> LyricsAnalysisBlockReason.LocalAudioUnavailable
        else -> null
    }
    val exportBlock = when {
        track.privacy.systemPrivate -> LyricsExportBlockReason.PrivateMedia
        track.privacy.isRestrictedCatalog -> LyricsExportBlockReason.RestrictedCatalog
        track.privacy.protectedChat == true -> LyricsExportBlockReason.ProtectedContent
        track.privacy.protectedChat == null -> LyricsExportBlockReason.UnknownPrivacy
        else -> null
    }
    return LyricsAudioUsePolicy(analysisBlock, exportBlock)
}
