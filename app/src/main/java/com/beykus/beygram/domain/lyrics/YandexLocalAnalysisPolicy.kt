package com.beykus.beygram.domain.lyrics

import com.beykus.beygram.domain.music.TrackAudioSource
import com.beykus.beygram.domain.music.TrackIdentity

/**
 * Positive, track-specific permission to process downloaded provider audio on this device.
 *
 * The list is deliberately empty. Yandex Music Terms of Use
 * (https://yandex.ru/legal/music_termsofuse/ru/) §2.7 prohibit copying, reproducing or processing
 * Content without Yandex's consent, and §2.8 lets Yandex restrict the use of individual Content.
 * Playback, a completed download, a subscription, a missing official lyric and the separate export
 * ban do not grant that consent. Only a documented permission for the exact track may add its
 * provider id here.
 */
internal object YandexLocalAnalysisPolicy {
    private val entitledTrackIds: Set<String> = emptySet()

    fun allows(track: TrackIdentity): Boolean =
        track.audioSource == TrackAudioSource.YandexMusic &&
            allowsTrack(track.providerTrackId, entitledTrackIds)

    /** Pure decision used by [allows] and tests; a missing or blank id is never entitled. */
    internal fun allowsTrack(trackId: String?, grantedTrackIds: Set<String>): Boolean {
        // Queue keys may append an album id (`ym:<trackId>:<albumId>`); the permission belongs to the track.
        val providerTrackId = trackId?.substringBefore(':')?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        return providerTrackId in grantedTrackIds
    }
}
