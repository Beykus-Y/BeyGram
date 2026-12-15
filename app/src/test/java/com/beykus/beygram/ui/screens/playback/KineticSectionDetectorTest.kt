package com.beykus.beygram.ui.screens.playback

import com.beykus.beygram.domain.lyrics.LyricsAttribution
import com.beykus.beygram.domain.lyrics.LyricsDocument
import com.beykus.beygram.domain.lyrics.LyricsSourceId
import com.beykus.beygram.domain.lyrics.LyricsSyncMode
import com.beykus.beygram.domain.lyrics.RichLyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KineticSectionDetectorTest {
    @Test
    fun repeatedTwoLineBlockIsRefrainAndUniqueLinesStayVerse() {
        val map = KineticSectionDetector.analyze(
            document("Alpha line", "Beta line", "Chorus one", "Chorus two", "Gamma line", "Delta line", "Chorus one", "Chorus two", "Epsilon line", "Zeta line")
        )
        val refrains = map.sections.indices.filter { map.sections[it] == KineticSection.Refrain }
        assertEquals(listOf(2, 3, 6, 7), refrains)
        assertEquals(0.4f, map.confidence, 0.0001f)
    }

    @Test
    fun aSingleRepeatedLineIsNotARefrain() {
        val map = KineticSectionDetector.analyze(document("Alpha line", "Beta line", "Alpha line", "Gamma line"))
        assertTrue(map.sections.all { it == KineticSection.Verse })
        assertEquals(0f, map.confidence, 0.0001f)
    }

    @Test
    fun anInstrumentalGapDoesNotBecomeTextButTheRepeatStillCounts() {
        val map = KineticSectionDetector.analyze(
            document("Chorus one", "Chorus two", "", "Chorus one", "Chorus two")
        )
        assertEquals(
            listOf(
                KineticSection.Refrain,
                KineticSection.Refrain,
                KineticSection.Verse,
                KineticSection.Refrain,
                KineticSection.Refrain,
            ),
            map.sections,
        )
    }

    @Test
    fun aSmallRepeatedCoupletInALongSongStaysVerse() {
        val unique = (1..26).map { "Unique line number $it" }
        val map = KineticSectionDetector.analyze(document("Chorus one", "Chorus two", *unique.toTypedArray(), "Chorus one", "Chorus two"))
        assertTrue(map.confidence < 0.2f)
        assertTrue(map.sections.all { it == KineticSection.Verse })
    }

    @Test
    fun casePunctuationAndCyrillicAreNormalized() {
        val map = KineticSectionDetector.analyze(
            document("Привет, мир!", "Как дела?", "ПРИВЕТ МИР", "как дела?")
        )
        assertEquals(listOf(KineticSection.Refrain, KineticSection.Refrain, KineticSection.Refrain, KineticSection.Refrain), map.sections)
    }

    @Test
    fun tooManyLinesSkipTheHeuristic() {
        val map = KineticSectionDetector.analyze(document(*(1..513).map { "Line $it" }.toTypedArray()))
        assertEquals(KineticSectionMap.Empty, map)
    }

    private fun document(vararg texts: String): LyricsDocument = LyricsDocument(
        syncMode = LyricsSyncMode.LineSynced,
        lines = texts.mapIndexed { index, text ->
            RichLyricLine(
                startMs = index * 1_000L,
                endMs = (index + 1) * 1_000L,
                text = text,
                isInstrumental = text.isBlank(),
            )
        },
        plainText = null,
        attribution = LyricsAttribution(LyricsSourceId.EmbeddedTags, "Embedded tags"),
    )
}