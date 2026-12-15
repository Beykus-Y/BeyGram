package com.beykus.beygram.ui.screens.playback

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import com.beykus.beygram.domain.lyrics.LyricWord
import com.beykus.beygram.domain.lyrics.RichLyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KineticLayoutTest {
    @Test
    fun compositionsFitInDisjointSlotsAndRepeatExactly() {
        val viewport = IntSize(460, 420)
        val metrics = listOf(IntSize(80, 68), IntSize(43, 38), IntSize(110, 50), IntSize(58, 60), IntSize(91, 48))
        val shapes = KineticComposition.entries.map { style ->
            val starts = checkNotNull(kineticPositions(style, metrics, viewport, 12f))
            assertEquals(starts, kineticPositions(style, metrics, viewport, 12f))
            val rectangles = starts.zip(metrics).map { (point, size) ->
                Rect(point.x, point.y, point.x + size.width, point.y + size.height)
            }
            rectangles.forEachIndexed { index, rect ->
                assertTrue(rect.left >= 0f && rect.top >= 0f)
                assertTrue(rect.right <= viewport.width && rect.bottom <= viewport.height)
                assertFalse(rectangles.drop(index + 1).any { it.overlaps(rect) })
            }
            starts
        }
        assertEquals(12, shapes.distinct().size)
        assertNull(kineticPositions(KineticComposition.Tower, metrics, IntSize(60, 60), 12f))
    }

    @Test
    fun diagonalWaveAndSplitHaveDistinctGeometry() {
        val viewport = IntSize(460, 420)
        val metrics = listOf(IntSize(80, 68), IntSize(43, 38), IntSize(110, 50), IntSize(58, 60), IntSize(91, 48))
        val diagonal = checkNotNull(kineticPositions(KineticComposition.Diagonal, metrics, viewport, 12f))
        assertTrue(diagonal.zipWithNext().all { (a, b) -> b.x > a.x && b.y > a.y })
        val wave = checkNotNull(kineticPositions(KineticComposition.Wave, metrics, viewport, 12f))
        assertTrue(wave[0].y != wave[1].y)
        val split = checkNotNull(kineticPositions(KineticComposition.Split, metrics, viewport, 12f))
        assertEquals(0f, split[0].x, 0.001f)
        assertTrue(split[3].x > split[0].x)
        assertTrue(split[3].y > split[2].y + 50f)
    }

    @Test
    fun editorialAndRibbonHaveDistinctHierarchy() {
        val viewport = IntSize(460, 420)
        val metrics = listOf(IntSize(80, 68), IntSize(43, 38), IntSize(110, 50), IntSize(58, 60), IntSize(91, 48))
        val editorial = checkNotNull(kineticPositions(KineticComposition.Editorial, metrics, viewport, 12f))
        assertTrue(editorial[0].x < editorial[2].x)
        assertTrue(editorial[0].y < editorial[2].y)
        val ribbon = checkNotNull(kineticPositions(KineticComposition.Ribbon, metrics, viewport, 12f))
        assertTrue(ribbon.all { it.y == ribbon[0].y })
        assertTrue(ribbon.zipWithNext().all { (a, b) -> b.x > a.x })
    }

    @Test
    fun tiltedRowsRotateAlternatelyAndKeepAReadableMargin() {
        val viewport = IntSize(460, 420)
        val metrics = listOf(IntSize(80, 68), IntSize(43, 38), IntSize(110, 50), IntSize(58, 60), IntSize(91, 48))
        val starts = checkNotNull(kineticPositions(KineticComposition.Tilted, metrics, viewport, 12f))
        assertTrue(starts.zip(metrics).all { (point, size) ->
            point.x >= 0f && point.y >= 0f &&
                point.x + size.width <= viewport.width && point.y + size.height <= viewport.height
        })
        assertEquals(-4f, kineticBaseRotation(KineticComposition.Tilted, 0), 0.001f)
        assertEquals(-4f, kineticBaseRotation(KineticComposition.Tilted, 1), 0.001f)
        assertEquals(3.5f, kineticBaseRotation(KineticComposition.Tilted, 2), 0.001f)
        assertEquals(-3f, kineticBaseRotation(KineticComposition.Tilted, 4), 0.001f)
        assertEquals(0f, kineticBaseRotation(KineticComposition.Stack, 0), 0.001f)
        assertNull(
            kineticPositions(KineticComposition.Tilted, List(5) { IntSize(120, 70) }, IntSize(460, 120), 12f),
        )
    }

    @Test
    fun ransomMixesFacesSizesAndTiltsWithinReadableBounds() {
        val viewport = IntSize(460, 420)
        val metrics = listOf(IntSize(80, 68), IntSize(43, 38), IntSize(110, 50), IntSize(58, 60), IntSize(91, 48), IntSize(70, 52))
        val starts = checkNotNull(kineticPositions(KineticComposition.Ransom, metrics, viewport, 12f))
        assertTrue(starts.zip(metrics).all { (point, size) ->
            point.x >= 0f && point.y >= 0f &&
                point.x + size.width <= viewport.width && point.y + size.height <= viewport.height
        })
        val specs = (0..5).map { kineticRansomSpec(1234, it) }
        assertTrue(specs.map { it.typeface }.toSet().size >= 3)
        assertTrue(specs.map { it.weight }.toSet().size >= 2)
        val scales = (0..5).map { kineticRansomScale(1234, it) }
        assertTrue(scales.all { it in 0.70f..1.06f })
        assertTrue(scales.toSet().size >= 3)
        val rotations = (0..5).map { kineticRansomRotation(1234, it) }
        assertTrue(rotations.all { it in -6f..5f })
        assertTrue(rotations.any { it != 0f })
        assertEquals(-2.5f, kineticBaseRotation(KineticComposition.Ransom, 1, 0), 0.001f)
    }

    @Test
    fun refrainAndVerseUseDistinctDeterministicCompositionPools() {
        val verse = (0..9).map { kineticComposition(it * 31, 4, KineticSection.Verse, refrainAware = true) }.toSet()
        val refrain = (0..9).map { kineticComposition(it * 31, 4, KineticSection.Refrain, refrainAware = true) }.toSet()
        assertEquals(
            setOf(
                KineticComposition.Hero,
                KineticComposition.Stack,
                KineticComposition.Zigzag,
                KineticComposition.Diagonal,
                KineticComposition.Wave,
                KineticComposition.Editorial,
                KineticComposition.Ribbon,
                KineticComposition.Tilted,
                KineticComposition.Ransom,
            ),
            verse,
        )
        assertEquals(
            setOf(
                KineticComposition.Arc,
                KineticComposition.Tower,
                KineticComposition.Split,
                KineticComposition.Diagonal,
                KineticComposition.Hero,
                KineticComposition.Editorial,
                KineticComposition.Ribbon,
                KineticComposition.Tilted,
                KineticComposition.Ransom,
            ),
            refrain,
        )
        assertEquals(KineticComposition.Hero, kineticComposition(7, 1, KineticSection.Refrain, refrainAware = true))
    }

    @Test
    fun songsWithoutADetectedRefrainKeepEveryCompositionAvailable() {
        val selected = (0..12).map { kineticComposition(it * 31, 4) }.toSet()
        assertEquals(KineticComposition.entries.toSet(), selected)
    }

    @Test
    fun consecutiveLinesNeverRepeatTheSameComposition() {
        val picks = (0..24).map { kineticComposition(1_000 + it, 4, KineticSection.Verse, refrainAware = true) }
        assertTrue(picks.zipWithNext().none { (previous, next) -> previous == next })
        val refrainPicks = (0..24).map { kineticComposition(2_000 + it, 4, KineticSection.Refrain, refrainAware = true) }
        assertTrue(refrainPicks.zipWithNext().none { (previous, next) -> previous == next })
        // Every five-line window contains a visibly rotated composition.
        for (start in 0..20) {
            val window = (start until start + 5).map {
                kineticComposition(3_000 + it, 4, KineticSection.Verse, refrainAware = true)
            }
            assertTrue(window.contains(KineticComposition.Tilted))
        }
    }

    @Test
    fun segmentationUsesRealBoundariesAndFallsBackForSyllablesAndRtl() {
        val line = RichLyricLine(
            startMs = 1_000,
            endMs = 2_500,
            text = "Bright night",
            words = listOf(LyricWord(1_000, 1_250, 0, 6), LyricWord(1_500, 2_000, 7, 12)),
        )
        assertEquals(listOf(KineticCue("Bright", 1_000, 1_250), KineticCue("night", 1_500, 2_000)), kineticCues(line))
        val split = line.copy(text = "Brightnight", words = line.words.mapIndexed { i, cue ->
            if (i == 0) cue else cue.copy(startCharIndex = 6, endCharIndexExclusive = 11)
        })
        assertEquals(listOf(KineticCue("Brightnight", 1_000, 2_500)), kineticCues(split))
        val rtl = line.copy(text = "שלום עולם", words = listOf(
            LyricWord(1_000, 1_250, 0, 4), LyricWord(1_500, 2_000, 5, 9),
        ))
        assertEquals(listOf(KineticCue(rtl.text, 1_000, 2_500)), kineticCues(rtl))
        val cyrillic = line.copy(text = "Новый свет", words = listOf(
            LyricWord(1_000, 1_250, 0, 5), LyricWord(1_500, 2_000, 6, 10),
        ))
        assertEquals(
            listOf(KineticCue("Новый", 1_000, 1_250), KineticCue("свет", 1_500, 2_000)),
            kineticCues(cyrillic),
        )
        val cjk = line.copy(text = "夜に駆ける", words = listOf(
            LyricWord(1_000, 1_200, 0, 1),
            LyricWord(1_200, 1_400, 1, 2),
            LyricWord(1_400, 1_700, 2, 3),
            LyricWord(1_700, 2_000, 3, 5),
        ))
        assertEquals(
            listOf(
                KineticCue("夜", 1_000, 1_200),
                KineticCue("に", 1_200, 1_400),
                KineticCue("駆", 1_400, 1_700),
                KineticCue("ける", 1_700, 2_000),
            ),
            kineticCues(cjk),
        )
        val tooMany = line.copy(
            text = (1..13).joinToString(" ") { "w$it" },
            words = (1..13).map { index ->
                val start = (index - 1) * 3
                LyricWord(index * 100L, index * 100L + 90L, start, start + 2)
            },
        )
        assertEquals(listOf(KineticCue(tooMany.text, 1_000, 2_500)), kineticCues(tooMany))
    }
}




