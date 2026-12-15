package com.beykus.beygram.media.bgbeat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

class BgBeatWaveformGeometryTest {
    private val waveform = listOf(
        BgBeatWaveformPeak(min = -0.2f, max = 0.3f),
        BgBeatWaveformPeak(min = -0.8f, max = 0.5f)
    )
    private val beats = listOf(
        beat(time = 5.0, downbeat = true),
        beat(time = 8.0, downbeat = false),
        beat(time = 11.0, downbeat = false)
    )

    @Test
    fun unchangedInputsReuseGeometryAndPreservePeakAndBeatPositions() {
        val cache = BgBeatWaveformGeometryCache()
        val geometry = cache.get(waveform, beats, durationSeconds = 10.0, widthPx = 120f, heightPx = 40f, density = 1f)

        // Playback fraction is consumed by drawing only; it cannot change the geometry cache key.
        val afterCursorMove = cache.get(waveform, beats, durationSeconds = 10.0, widthPx = 120f, heightPx = 40f, density = 1f)

        assertSame(geometry, afterCursorMove)
        assertEquals(30f, bgBeatWaveformCursorX(geometry.widthPx, 0.25f), 0.001f)
        assertEquals(90f, bgBeatWaveformCursorX(geometry.widthPx, 0.75f), 0.001f)
        assertEquals(2, geometry.bars.size)
        assertEquals(9f, geometry.bars[0].height, 0.001f)
        assertEquals(24f, geometry.bars[1].height, 0.001f)
        assertEquals(0f, geometry.bars[0].x, 0.001f)
        assertEquals(60f, geometry.bars[1].x, 0.001f)
        assertEquals(59.5f, geometry.bars[0].width, 0.001f)
        assertEquals(2, geometry.markers.size)
        assertEquals(60f, geometry.markers[0].x, 0.001f)
        assertEquals(32f, geometry.markers[0].top, 0.001f)
        assertEquals(2f, geometry.markers[0].strokeWidth, 0.001f)
        assertEquals(1f, geometry.markers[1].strokeWidth, 0.001f)
    }

    @Test
    fun waveformBeatDataSizeAndDensityInvalidateGeometry() {
        val cache = BgBeatWaveformGeometryCache()
        val initial = cache.get(waveform, beats, durationSeconds = 10.0, widthPx = 120f, heightPx = 40f, density = 1f)
        val changedWaveform = cache.get(
            waveform = waveform + BgBeatWaveformPeak(min = -1f, max = 0.25f),
            beats = beats,
            durationSeconds = 10.0,
            widthPx = 120f,
            heightPx = 40f,
            density = 1f
        )
        val changedBeats = cache.get(
            waveform = waveform,
            beats = beats.take(1),
            durationSeconds = 10.0,
            widthPx = 120f,
            heightPx = 40f,
            density = 1f
        )
        val changedSize = cache.get(waveform, beats, durationSeconds = 10.0, widthPx = 121f, heightPx = 40f, density = 1f)
        val changedDensity = cache.get(waveform, beats, durationSeconds = 10.0, widthPx = 121f, heightPx = 40f, density = 2f)
        val changedDuration = cache.get(waveform, beats, durationSeconds = 20.0, widthPx = 121f, heightPx = 40f, density = 2f)

        assertNotSame(initial, changedWaveform)
        assertEquals(3, changedWaveform.bars.size)
        assertNotSame(changedWaveform, changedBeats)
        assertEquals(1, changedBeats.markers.size)
        assertNotSame(changedBeats, changedSize)
        assertEquals(121f, changedSize.widthPx, 0.001f)
        assertNotSame(changedSize, changedDensity)
        assertNotSame(changedDensity, changedDuration)
        assertEquals(30.25f, changedDuration.markers[0].x, 0.001f)
    }

    @Test
    fun seekDragCoordinatesStayClampedToTheWaveWidth() {
        assertEquals(0f, bgBeatSeekFraction(0f, 100f), 0.001f)
        assertEquals(0.5f, bgBeatSeekFraction(50f, 100f), 0.001f)
        assertEquals(1f, bgBeatSeekFraction(125f, 100f), 0.001f)
        assertEquals(1f, bgBeatSeekFraction(5f, 0f), 0.001f)
    }

    @Test
    fun inPlacePeakMutationInvalidatesTheSnapshot() {
        val cache = BgBeatWaveformGeometryCache()
        val mutableWaveform = mutableListOf(BgBeatWaveformPeak(min = 0f, max = 0.2f))
        val first = cache.get(mutableWaveform, emptyList(), 0.0, 100f, 40f, 1f)

        mutableWaveform[0] = BgBeatWaveformPeak(min = 0f, max = 0.8f)
        val updated = cache.get(mutableWaveform, emptyList(), 0.0, 100f, 40f, 1f)

        assertNotSame(first, updated)
        assertEquals(6f, first.bars.single().height, 0.001f)
        assertEquals(24f, updated.bars.single().height, 0.001f)
    }

    private fun beat(time: Double, downbeat: Boolean) = BgBeatBeat(
        time = time,
        strength = 1f,
        confidence = 1f,
        beatInBar = 1,
        barIndex = 0,
        downbeat = downbeat,
        extrapolated = false
    )
}
