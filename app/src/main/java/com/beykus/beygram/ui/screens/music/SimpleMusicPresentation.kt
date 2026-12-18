package com.beykus.beygram.ui.screens.music

import com.beykus.beygram.data.music.provider.ProviderCovers
import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.playback.PlaybackState

internal data class SimpleLocalCover(val path: String?, val audio: String? = null)

/** Stable UI-only projection: position ticks must not recompose the screen. */
internal data class SimpleMusicPlayback(
    val item: PlaybackItem?,
    val action: SimpleTrackAction,
) {
    fun matches(recording: SimpleRecording): Boolean {
        val origin = (recording as? SimpleRecording.Telegram)?.track?.origin ?: return false
        // Provider player occurrences do not carry a Yandex sign-in generation. Never infer ownership from a bare key.
        val playing = item ?: return false
        return playing.origin == origin && playing.accountId == origin.accountId && playing.isMusic && !playing.systemPrivate
    }

    fun cover(recording: SimpleRecording): SimpleLocalCover? = when (recording) {
        is SimpleRecording.Telegram -> item?.takeIf { matches(recording) }?.let {
            val art = it.artworkPath?.takeIf(String::isNotBlank)
            val audio = it.path.takeIf(String::isNotBlank)
            if (art != null || audio != null) SimpleLocalCover(art, audio) else null
        }
        // Already-resolved provider files only; entering Simple never makes a cover request.
        is SimpleRecording.Catalog -> recording.track.coverUrl?.let(ProviderCovers::cachedPath)?.let { SimpleLocalCover(it) }
    }
}

internal fun PlaybackState.simpleMusicPlayback(): SimpleMusicPlayback = SimpleMusicPlayback(item, when {
    failed -> SimpleTrackAction.Retry
    ended -> SimpleTrackAction.Play
    playing -> SimpleTrackAction.Playing
    isBuffering || waitingForNetwork || waitingForFocus || intentPlaying -> SimpleTrackAction.Loading
    started -> SimpleTrackAction.Continue
    else -> SimpleTrackAction.Play
})
