package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.data.speech.SpeechWord
import com.beykus.beygram.playback.PlaybackState

internal fun speechPositionAt(anchorPositionMs: Long, elapsedMs: Long, speed: Float): Long =
    anchorPositionMs + (elapsedMs.coerceAtLeast(0L) * speed.coerceAtLeast(0f)).toLong()

/** Recognition and the player both use milliseconds on the source media timeline. */
internal class SpeechWordTimeline(words: List<SpeechWord>) {
    private val timed = words.withIndex()
        .filter { (_, word) -> word.startMs >= 0L && word.endMs > word.startMs }
        .sortedBy { it.value.startMs }
    fun activeWord(key: String, playback: PlaybackState): Int {
        if (playback.item?.key != key || !playback.started || !playback.playing ||
            playback.isBuffering || playback.ended || playback.failed
        ) return -1
        val position = playback.positionMs
        if (position < 0L || playback.durationMs > 0L && position >= playback.durationMs) return -1

        var low = 0
        var high = timed.size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (timed[middle].value.startMs <= position) low = middle + 1
            else high = middle
        }
        if (low == 0) return -1
        // The latest word to have started remains current through pauses between words.
        val current = timed[low - 1]
        // Keep the latest started word current throughout any gap before the next word.
        val isLastStartedWord = low == timed.size
        return current.index.takeIf {
            !isLastStartedWord || current.value.endMs > position ||
                position - current.value.endMs in 0L..FINAL_WORD_HOLD_MS
        } ?: -1
    }

    private companion object {
        const val FINAL_WORD_HOLD_MS = 300L
    }
}
