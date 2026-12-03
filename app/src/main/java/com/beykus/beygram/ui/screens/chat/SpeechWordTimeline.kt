package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.data.speech.SpeechWord
import com.beykus.beygram.playback.PlaybackState
import com.beykus.beygram.playback.SPEECH_POSITION_UPDATE_INTERVAL_MS

/** Recognition and the player both use milliseconds on the source media timeline. */
internal class SpeechWordTimeline(words: List<SpeechWord>) {
    private val timed = words.withIndex()
        .filter { (_, word) -> word.startMs >= 0L && word.endMs > word.startMs }
        .sortedBy { it.value.startMs }
    private val latestEnd = LongArray(timed.size).also { ends ->
        var previous = 0L
        timed.forEachIndexed { index, (_, word) ->
            previous = maxOf(previous, word.endMs)
            ends[index] = previous
        }
    }

    fun activeWord(key: String, playback: PlaybackState): Int {
        if (playback.item?.key != key || !playback.started || playback.ended || playback.failed) return -1
        val position = playback.positionMs
        if (position < 0L || playback.durationMs > 0L && position >= playback.durationMs) return -1

        var low = 0
        var high = timed.size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (timed[middle].value.startMs <= position) low = middle + 1
            else high = middle
        }
        var previous = low - 1
        while (previous >= 0 && latestEnd[previous] > position) {
            val word = timed[previous]
            if (word.value.endMs > position) return word.index
            previous--
        }
        val last = timed.getOrNull(low - 1) ?: return -1
        val next = timed.getOrNull(low) ?: return -1
        // Keep a highlight across gaps shorter than one regular position update, never across silence at the end.
        val gap = next.value.startMs - last.value.endMs
        return if (gap in 0..SPEECH_POSITION_UPDATE_INTERVAL_MS) last.index else -1
    }
}
