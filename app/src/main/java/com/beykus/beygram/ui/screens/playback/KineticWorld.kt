package com.beykus.beygram.ui.screens.playback

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/** Where one phrase lives in the bounded virtual canvas. */
internal data class KineticWorldPlacement(
    val x: Float,
    val y: Float,
    val rotation: Float,
    val yaw: Float,
    val pitch: Float,
    val scale: Float,
)

/** The world-space camera. Layer transforms subtract this pose from each placement. */
internal data class KineticCameraPose(
    val x: Float,
    val y: Float,
    val zoom: Float,
    val roll: Float,
    val yaw: Float,
    val pitch: Float,
)

/** Deterministic chain of phrases across a virtual canvas; no unbounded scene accumulation. */
internal class KineticWorldLayout(
    phrases: List<KineticPhrase>,
    viewport: IntSize,
    trackKey: String,
) {
    val placements: List<KineticWorldPlacement> = build(phrases, viewport, trackKey)

    private fun build(
        phrases: List<KineticPhrase>,
        viewport: IntSize,
        trackKey: String,
    ): List<KineticWorldPlacement> {
        if (phrases.isEmpty()) return emptyList()
        val width = viewport.width.coerceAtLeast(1).toFloat()
        val height = viewport.height.coerceAtLeast(1).toFloat()
        val out = ArrayList<KineticWorldPlacement>(phrases.size)
        var x = 0f
        var y = 0f
        var previousDirection = 0
        phrases.forEachIndexed { index, phrase ->
            if (index > 0) {
                val hash = (31 * trackKey.hashCode() + index * 131 + phrase.text.hashCode())
                var direction = Math.floorMod(hash, DIRECTIONS.size)
                if (DIRECTIONS[direction] == opposite(DIRECTIONS[previousDirection])) {
                    direction = (direction + 1) % DIRECTIONS.size
                }
                previousDirection = direction
                val step = STEPS[Math.floorMod(hash / 7, STEPS.size)]
                x += DIRECTIONS[direction].first * width * step
                y += DIRECTIONS[direction].second * height * (step * 0.72f)
            }
            val hash = (31 * trackKey.hashCode() + index * 197 + phrase.text.hashCode())
            out += KineticWorldPlacement(
                x = x,
                y = y,
                rotation = ROTATIONS[Math.floorMod(hash, ROTATIONS.size)],
                yaw = YAWS[Math.floorMod(hash / 3, YAWS.size)],
                pitch = PITCHES[Math.floorMod(hash / 5, PITCHES.size)],
                scale = SCALES[Math.floorMod(hash / 11, SCALES.size)],
            )
        }
        return out
    }

    private fun opposite(value: Pair<Float, Float>): Pair<Float, Float> =
        -value.first to -value.second

    private companion object {
        val DIRECTIONS = listOf(
            1f to 0f,
            0f to -1f,
            0.82f to -0.72f,
            -1f to 0f,
            0f to 1f,
            -0.82f to 0.72f,
            0.8f to 0.8f,
            -0.8f to -0.8f,
        )
        val STEPS = floatArrayOf(0.62f, 0.82f, 1.02f)
        val ROTATIONS = floatArrayOf(-7f, -4f, -2f, 2f, 4f, 7f)
        val YAWS = floatArrayOf(-44f, -30f, -20f, -10f, 0f, 10f, 20f, 30f, 44f)
        val PITCHES = floatArrayOf(-4f, -2f, 0f, 2f, 4f)
        val SCALES = floatArrayOf(0.88f, 0.94f, 1f)
    }
}

/**
 * Camera for the current phrase. A phrase change travels from the previous phrase centre to
 * the current focus, while the previous scene rolls/yaws out of frame instead of fading.
 */
internal fun kineticWorldCameraPose(
    current: KineticWorldPlacement,
    previous: KineticWorldPlacement?,
    focus: Offset,
    viewport: IntSize,
    transitionProgress: Float,
    transitionActive: Boolean,
    targetZoom: Float,
    focusStrength: Float,
    reveal: Float,
): KineticCameraPose {
    val center = Offset(viewport.width / 2f, viewport.height / 2f)
    val focusOffset = (focus - center) * (focusStrength * (1f - reveal).coerceIn(0f, 1f))
    val anchorX = current.x + focusOffset.x
    val anchorY = current.y + focusOffset.y
    val settledZoom = 1f + (targetZoom.coerceAtLeast(1f) - 1f) * (1f - reveal).coerceIn(0f, 1f)
    if (!transitionActive || previous == null) {
        return KineticCameraPose(
            x = anchorX,
            y = anchorY,
            zoom = settledZoom,
            roll = current.rotation,
            yaw = current.yaw,
            pitch = current.pitch,
        )
    }
    val p = transitionProgress.coerceIn(0f, 1f)
    val eased = p * p * (3f - 2f * p)
    val dx = anchorX - previous.x
    val dy = anchorY - previous.y
    val distance = hypot(dx, dy)
    val arc = if (distance > 1f) sin(PI * eased).toFloat() * minOf(viewport.width, viewport.height) * 0.065f else 0f
    val arcX = if (distance > 1f) -dy / distance * arc else 0f
    val arcY = if (distance > 1f) dx / distance * arc else 0f
    return KineticCameraPose(
        x = previous.x + dx * eased + arcX,
        y = previous.y + dy * eased + arcY,
        zoom = 1f + (settledZoom - 1f) * eased,
        roll = previous.rotation + (current.rotation - previous.rotation) * eased,
        yaw = previous.yaw + (current.yaw - previous.yaw) * eased,
        pitch = previous.pitch + (current.pitch - previous.pitch) * eased,
    )
}

/** Layer transform for one placement. */
internal data class KineticSceneLayer(
    val translationX: Float,
    val translationY: Float,
    val scale: Float,
    val rotationZ: Float,
    val rotationY: Float,
    val rotationX: Float,
)

internal fun kineticSceneLayer(placement: KineticWorldPlacement, camera: KineticCameraPose): KineticSceneLayer =
    KineticSceneLayer(
        translationX = (placement.x - camera.x) * camera.zoom,
        translationY = (placement.y - camera.y) * camera.zoom,
        scale = placement.scale * camera.zoom,
        rotationZ = placement.rotation - camera.roll,
        rotationY = placement.yaw - camera.yaw,
        rotationX = placement.pitch - camera.pitch,
    )

/** How strongly the active word is pulled to the centre of the frame. */
internal fun kineticFocusStrength(composition: KineticComposition?, energetic: Boolean): Float =
    if (kineticCinematicComposition(composition)) {
        if (energetic) 1f else 0.8f
    } else {
        0f
    }

/** Keep the camera from turning a nearly edge-on scene into unreadable text. */
internal fun kineticSafeYaw(yaw: Float, reducedMotion: Boolean): Float =
    if (reducedMotion) 0f else yaw.coerceIn(-75f, 75f)

internal fun kineticWorldDistance(a: KineticWorldPlacement, b: KineticWorldPlacement): Float =
    max(abs(a.x - b.x), abs(a.y - b.y))