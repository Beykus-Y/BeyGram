package com.beykus.beygram.ui.screens.playback

import com.beykus.beygram.domain.lyrics.LyricWord
import com.beykus.beygram.domain.lyrics.LyricsAttribution
import com.beykus.beygram.domain.lyrics.LyricsDocument
import com.beykus.beygram.domain.lyrics.LyricsSourceId
import com.beykus.beygram.domain.lyrics.LyricsSyncMode
import com.beykus.beygram.domain.lyrics.RichLyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KineticPhraseTest {
    private fun document(line: RichLyricLine) = LyricsDocument(
        syncMode = LyricsSyncMode.LineSynced,
        lines = listOf(line),
        plainText = null,
        attribution = LyricsAttribution(LyricsSourceId.EmbeddedTags, "Embedded tags"),
    )

    @Test
    fun aLongLineOnlySourceBecomesSeveralBalancedVisualPhrases() {
        val line = RichLyricLine(
            startMs = 1_000,
            endMs = 13_000,
            text = "я долго искал тебя среди тысяч лиц но так и не смог найти дорогу обратно домой",
        )
        val timeline = KineticPhraseTimeline(document(line))
        assertTrue(timeline.phrases.size in 3..7)
        assertTrue(timeline.phrases.all { it.cues.size in 1..5 })
        assertTrue(timeline.phrases.all { it.estimatedWords })
        assertTrue(timeline.phrases.all { it.startMs >= 1_000 && it.endMs <= 13_000 })
        assertTrue(timeline.phrases.zipWithNext().all { (a, b) -> b.startMs >= a.startMs })
        val words = timeline.phrases.flatMap { phrase -> phrase.cues.map { it.text } }
        assertEquals(line.text.split(" ").size, words.size)
    }

    @Test
    fun twoWordLinesBecomeOnePhrase() {
        val line = RichLyricLine(1_000, 3_000, "Первый кадр")
        val timeline = KineticPhraseTimeline(document(line))
        assertEquals(1, timeline.phrases.size)
        assertEquals(2, timeline.phrases.single().cues.size)
        assertEquals(0, timeline.activePhraseAt(1_500))
    }

    @Test
    fun realWordTimingsAreNeverReplacedByEstimates() {
        val words = (1..15).map { index ->
            val start = (index - 1) * 2
            LyricWord(
                startMs = index * 300L,
                endMs = index * 300L + 240L,
                startCharIndex = start,
                endCharIndexExclusive = start + 1,
            )
        }
        val text = (1..15).joinToString(" ") { ('a' + it - 1).toString() }
        val line = RichLyricLine(300, 5_000, text, words = words)
        val timeline = KineticPhraseTimeline(document(line))
        assertTrue(timeline.phrases.size >= 3)
        assertFalse(timeline.phrases.any { it.estimatedWords })
        val cues = timeline.phrases.flatMap { it.cues }
        assertEquals(15, cues.size)
        assertEquals(300L, cues.first().startMs)
        assertEquals(4_740L, cues.last().endMs)
        assertEquals("a", cues.first().text)
        assertEquals("o", cues.last().text)
    }

    @Test
    fun punctuationAndPausesShapeThePhraseBoundaries() {
        val line = RichLyricLine(
            startMs = 1_000,
            endMs = 9_000,
            text = "first two, then three four five six seven eight nine",
        )
        val timeline = KineticPhraseTimeline(document(line))
        assertTrue(timeline.phrases.size >= 2)
        assertTrue(timeline.phrases.first().text.contains("first two"))
        assertTrue(timeline.phrases.first().cues.size <= 3)
        assertTrue(timeline.phrases.all { it.cues.size <= 5 })
    }

    @Test
    fun rtlAndCjkLineOnlySourcesKeepSafeRuns() {
        val rtl = KineticPhraseTimeline(
            document(RichLyricLine(1_000, 5_000, "שלום עולם זה שיר ארוך מאוד")),
        )
        assertEquals(1, rtl.phrases.size)
        assertEquals(rtl.phrases.single().text, rtl.phrases.single().cues.single().text)

        val cjk = KineticPhraseTimeline(
            document(RichLyricLine(1_000, 6_000, "夜に駆ける君の声が聞こえる")),
        )
        assertTrue(cjk.phrases.size >= 1)
        assertTrue(cjk.phrases.flatMap { it.cues }.all { it.text.isNotBlank() })
        assertEquals(
            "夜に駆ける君の声が聞こえる",
            cjk.phrases.flatMap { it.cues }.joinToString("") { it.text },
        )
    }

    @Test
    fun theTimelineFindsTheActiveVisualPhraseAndItsGaps() {
        val line = RichLyricLine(
            startMs = 1_000,
            endMs = 7_000,
            text = "one two three four five six seven eight nine ten",
        )
        val timeline = KineticPhraseTimeline(document(line))
        assertTrue(timeline.phrases.size >= 2)
        val first = timeline.phrases.first()
        val second = timeline.phrases[1]
        assertEquals(0, timeline.activePhraseAt(first.startMs + 10))
        assertEquals(1, timeline.activePhraseAt(second.startMs + 10))
        assertEquals(-1, timeline.activePhraseAt(timeline.phrases.last().endMs + 10))
    }
}