package com.beykus.beygram.domain.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsTimelineTest {
    private val attribution = LyricsAttribution(LyricsSourceId.LrcLib, "LRCLIB")

    @Test
    fun explicitEndsLeaveGapsAndBackgroundOverlapCanRevealThePreviousVocal() {
        val document = LyricsDocument(
            syncMode = LyricsSyncMode.WordSynced,
            lines = listOf(
                RichLyricLine(1_000, 2_500, "lead"),
                RichLyricLine(1_300, 1_600, "backing", isBackgroundVocal = true),
                RichLyricLine(3_000, 3_900, "next"),
            ),
            plainText = null,
            attribution = attribution,
        )
        val timeline = LyricsTimeline(document)
        for ((time, line) in listOf(
            999L to -1, 1_000L to 0, 1_300L to 1, 1_600L to 0, 2_499L to 0,
            2_500L to -1, 3_000L to 2, 3_900L to -1, 1_800L to 0, 100L to -1,
        )) {
            assertEquals("at $time ms", line, timeline.activeLineAt(time))
        }
    }

    @Test
    fun lineOnlyUsesTheNextBoundaryAndPlainHasNoActiveLine() {
        val lineOnly = LyricsDocument(
            syncMode = LyricsSyncMode.LineSynced,
            lines = listOf(RichLyricLine(1_000, text = "one"), RichLyricLine(2_000, text = "two")),
            plainText = null,
            attribution = attribution,
        )
        assertEquals(0, LyricsTimeline(lineOnly).activeLineAt(1_999))
        assertEquals(1, LyricsTimeline(lineOnly).activeLineAt(2_000))
        assertEquals(-1, LyricsTimeline(lineOnly.copy(syncMode = LyricsSyncMode.Plain)).activeLineAt(2_000))
    }
}
