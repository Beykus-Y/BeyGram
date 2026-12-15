package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.data.speech.SpeechWord
import com.beykus.beygram.playback.PlaybackState

internal fun speechPositionAt(anchorPositionMs: Long, elapsedMs: Long, speed: Float): Long =
    anchorPositionMs + (elapsedMs.coerceAtLeast(0L) * speed.coerceAtLeast(0f)).toLong()

internal val SpeechWord.hasTiming: Boolean get() = startMs >= 0L && endMs > startMs

/** Recognition and the player both use milliseconds on the source media timeline. */
internal class SpeechWordTimeline(words: List<SpeechWord>) {
    private val timed = words.withIndex()
        .filter { (_, word) -> word.hasTiming }
        .sortedBy { it.value.startMs }

    val hasTimings: Boolean get() = timed.isNotEmpty()

    fun activeWord(key: String, playback: PlaybackState): Int {
        val position = positionFor(key, playback) ?: return -1
        if (playback.durationMs > 0L && position >= playback.durationMs) return -1
        val current = timed.getOrNull(lastStartedAt(position)) ?: return -1
        return current.index.takeIf {
            current.value.endMs > position || position - current.value.endMs in 0L..WORD_HOLD_MS
        } ?: -1
    }

    /**
     * Boundary between words already reached by the player and words still ahead. It is independent from
     * [activeWord]: between words the highlight clears, but everything spoken so far must stay undimmed.
     * Returns -1 when nothing has started yet or the track state is not usable; [hasTimings] distinguishes
     * a transcript without valid timing from playback that is still before the first word.
     */
    fun spokenWord(key: String, playback: PlaybackState): Int {
        val position = positionFor(key, playback) ?: return -1
        return timed.getOrNull(lastStartedAt(position))?.index ?: -1
    }

    private fun positionFor(key: String, playback: PlaybackState): Long? {
        if (playback.item?.key != key || !playback.started || !playback.playing ||
            playback.isBuffering || playback.ended || playback.failed
        ) return null
        return playback.positionMs.takeIf { it >= 0L }
    }

    /** Index into [timed] of the last word whose start is at or before [position], or -1. */
    private fun lastStartedAt(position: Long): Int {
        var low = 0
        var high = timed.size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (timed[middle].value.startMs <= position) low = middle + 1
            else high = middle
        }
        return low - 1
    }

    private companion object {
        const val WORD_HOLD_MS = 300L
    }
}
