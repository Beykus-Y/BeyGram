package com.beykus.beygram.domain.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechLyricAlignmentTest {
    private val source = listOf("we turn around slow", "the river keeps time", "we turn around slow", "until the morning rises")
    private val tokens = source.flatMap { it.split(' ') }
    private val canonical = tokens.mapIndexed { index, text -> VocalWord(text, 1_000L + index * 700, 1_300L + index * 700) }

    @Test
    fun keepsExistingGoodWordTiming() {
        assertSame(SpeechLyricAlignment.Confirmed, alignSpeechLyrics(document(timed = true), canonical, 30_000L))
    }

    @Test
    fun correctsGlobalOffsetAndTempoWithoutChangingTheText() {
        val audio = canonical.map { it.copy(startMs = it.startMs * 12 / 10 + 3_000, endMs = it.endMs * 12 / 10 + 3_000) }
        val original = document(timed = true)
        val adjusted = alignSpeechLyrics(original, audio, 30_000L) as SpeechLyricAlignment.Adjusted
        assertEquals(source, adjusted.document.lines.map { it.text })
        assertEquals(audio.map { it.startMs }, adjusted.document.lines.flatMap { line -> line.words.map { it.startMs } })
        assertEquals(1_000L, original.lines.first().startMs)
    }

    @Test
    fun reanchorsLocalDriftWhenTheSongSynchronizesAgain() {
        val audio = canonical.mapIndexed { index, word ->
            val shift = if (index in 4..7) 900L else if (index in 8..11) 650L else 0L
            word.copy(startMs = word.startMs + shift, endMs = word.endMs + shift)
        }.sortedBy { it.startMs }
        val original = document(timed = true)
        val adjusted = alignSpeechLyrics(original, audio, 30_000L) as SpeechLyricAlignment.Adjusted
        assertEquals(audio[4].startMs, adjusted.document.lines[1].startMs)
        assertEquals(source, adjusted.document.lines.map { it.text })
    }

    @Test
    fun keepsOriginalWordsAcrossAReplacementDeletionInsertionAndRepeat() {
        val audio = canonical.toMutableList()
        audio[5] = audio[5].copy(text = "road")
        audio.removeAt(6)
        audio.add(11, VocalWord("extra", canonical[11].endMs + 25, canonical[11].endMs + 100))
        audio.sortBy { it.startMs }
        val adjusted = alignSpeechLyrics(document(timed = false), audio, 30_000L) as SpeechLyricAlignment.Adjusted
        assertEquals(source, adjusted.document.lines.map { it.text })
        assertEquals(canonical[12].startMs, adjusted.document.lines[3].words.first().startMs)
        assertTrue(adjusted.document.lines[1].words.size == 4)
    }

    @Test
    fun rejectsADifferentSongEvenWhenOneRefrainMatches() {
        val audio = canonical.mapIndexed { index, word -> word.copy(text = if (index in 0..3) word.text else "different") }
        assertSame(SpeechLyricAlignment.InsufficientMatch, alignSpeechLyrics(document(timed = true), audio, 30_000L))
    }

    private fun document(timed: Boolean): LyricsDocument = LyricsDocument(
        syncMode = if (timed) LyricsSyncMode.WordSynced else LyricsSyncMode.Plain,
        lines = source.mapIndexed { index, line ->
            val words = if (timed) Regex("[a-z]+").findAll(line).mapIndexed { offset, word ->
                val hearing = canonical[index * 4 + offset]
                LyricWord(hearing.startMs, hearing.endMs, word.range.first, word.range.last + 1)
            }.toList() else emptyList()
            RichLyricLine(words.firstOrNull()?.startMs, words.lastOrNull()?.endMs, line, words = words)
        },
        plainText = source.joinToString("\n"),
        attribution = LyricsAttribution(LyricsSourceId.EmbeddedTags, "test"),
    )
}
