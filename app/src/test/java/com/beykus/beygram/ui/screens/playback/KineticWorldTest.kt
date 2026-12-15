package com.beykus.beygram.ui.screens.playback

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KineticWorldTest {
    private val viewport = IntSize(400, 600)
    private val phrases = listOf(
        phrase(0, "first line", 1_000, 2_500),
        phrase(1, "second line", 2_500, 4_000),
        phrase(2, "third line", 4_000, 5_500),
    )

    private fun phrase(index: Int, text: String, start: Long, end: Long) =
        KineticPhrase(
            index = index,
            lineIndex = index,
            text = text,
            cues = listOf(KineticCue(text, start, end)),
            startMs = start,
            endMs = end,
            estimatedWords = false,
            phraseInLine = 0,
            phrasesInLine = 1,
        )

    @Test
    fun placementsAreDeterministicAndSpatiallyDistinct() {
        val first = KineticWorldLayout(phrases, viewport, "track")
        val second = KineticWorldLayout(phrases, viewport, "track")
        assertEquals(first.placements, second.placements)
        assertEquals(3, first.placements.size)
        assertTrue(first.placements.zipWithNext().all { (a, b) -> kineticWorldDistance(a, b) > 0f })
        first.placements.forEach {
            assertTrue(it.yaw in -44f..44f)
            assertTrue(it.pitch in -4f..4f)
            assertTrue(it.rotation in -7f..7f)
            assertTrue(it.scale in 0.88f..1f)
        }
        assertNotEquals(
            first.placements[1].x to first.placements[1].y,
            first.placements[0].x to first.placements[0].y,
        )
    }

    @Test
    fun cameraTravelsFromPreviousPlacementToCurrentFocus() {
        val previous = KineticWorldPlacement(0f, 0f, 6f, 20f, 2f, 1f)
        val current = KineticWorldPlacement(300f, 100f, -4f, -14f, -2f, 1f)
        val start = kineticWorldCameraPose(
            current = current,
            previous = previous,
            focus = Offset(40f, 30f),
            viewport = viewport,
            transitionProgress = 0f,
            transitionActive = true,
            targetZoom = 1.3f,
            focusStrength = 1f,
            reveal = 0f,
        )
        assertEquals(previous.x, start.x, 0.001f)
        assertEquals(previous.y, start.y, 0.001f)
        assertEquals(1f, start.zoom, 0.001f)
        assertEquals(previous.yaw, start.yaw, 0.001f)
        val end = kineticWorldCameraPose(
            current = current,
            previous = previous,
            focus = Offset(240f, 330f),
            viewport = viewport,
            transitionProgress = 1f,
            transitionActive = true,
            targetZoom = 1.3f,
            focusStrength = 1f,
            reveal = 0f,
        )
        assertEquals(current.x + 40f, end.x, 0.001f)
        assertEquals(current.y + 30f, end.y, 0.001f)
        assertEquals(1.3f, end.zoom, 0.001f)
        assertEquals(current.yaw, end.yaw, 0.001f)
    }

    @Test
    fun revealReturnsTheCameraToThePhraseCentre() {
        val placed = KineticWorldPlacement(120f, -30f, 2f, 8f, 1f, 1f)
        val pose = kineticWorldCameraPose(
            current = placed,
            previous = null,
            focus = Offset(380f, 40f),
            viewport = viewport,
            transitionProgress = 1f,
            transitionActive = false,
            targetZoom = 1.3f,
            focusStrength = 1f,
            reveal = 1f,
        )
        assertEquals(placed.x, pose.x, 0.001f)
        assertEquals(placed.y, pose.y, 0.001f)
        assertEquals(1f, pose.zoom, 0.001f)
    }

    @Test
    fun layerTransformCancelsTheCurrentPlacementAtRest() {
        val placement = KineticWorldPlacement(120f, -30f, 4f, 12f, 2f, 0.94f)
        val camera = KineticCameraPose(120f, -30f, 1f, 4f, 12f, 2f)
        val layer = kineticSceneLayer(placement, camera)
        assertEquals(0f, layer.translationX, 0.001f)
        assertEquals(0f, layer.translationY, 0.001f)
        assertEquals(0.94f, layer.scale, 0.001f)
        assertEquals(0f, layer.rotationZ, 0.001f)
        assertEquals(0f, layer.rotationY, 0.001f)
        assertEquals(0f, layer.rotationX, 0.001f)
    }

    @Test
    fun compactCompositionsGetStrongerFocusAndYawStaysReadable() {
        assertTrue(kineticFocusStrength(KineticComposition.Stack, energetic = true) >
            kineticFocusStrength(KineticComposition.Editorial, energetic = true))
        assertEquals(0f, kineticSafeYaw(60f, reducedMotion = true), 0.001f)
        assertEquals(60f, kineticSafeYaw(60f, reducedMotion = false), 0.001f)
        assertEquals(75f, kineticSafeYaw(140f, reducedMotion = false), 0.001f)
    }
}