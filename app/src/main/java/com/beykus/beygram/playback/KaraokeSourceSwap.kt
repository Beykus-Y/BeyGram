package com.beykus.beygram.playback

internal enum class KaraokeSourceSwap { Stale, Refused, Applied }

/** Commit only to the same track, with the position and play intent of this final coherent snapshot. */
internal fun applyKaraokeSource(
    expectedKey: String,
    sourcePath: String,
    playback: PlaybackState,
    replace: (path: String, positionMs: Long, play: Boolean) -> Boolean,
): KaraokeSourceSwap {
    if (playback.item?.key != expectedKey) return KaraokeSourceSwap.Stale
    return if (replace(sourcePath, playback.positionMs, playback.intentPlaying || playback.playing)) {
        KaraokeSourceSwap.Applied
    } else {
        KaraokeSourceSwap.Refused
    }
}
