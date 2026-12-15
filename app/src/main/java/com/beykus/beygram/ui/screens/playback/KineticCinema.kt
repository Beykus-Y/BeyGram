package com.beykus.beygram.ui.screens.playback

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

internal fun KineticMotionOptions.cinemaEnabled(): Boolean =
    followCamera && cinemaCamera && kineticMotionActive(this) && !powerSaver

internal enum class KineticCinemaMove(val durationMs: Long) {
    Orbit(550L),
    Lift(650L),
}

internal fun kineticCinemaMove(sectionChanged: Boolean, even: Boolean): KineticCinemaMove =
    if (sectionChanged || even) KineticCinemaMove.Lift else KineticCinemaMove.Orbit

internal data class KineticCinemaPose(
    val offset: Offset,
    val yaw: Float,
    val pitch: Float,
    val roll: Float,
    val scale: Float,
    val dolly: Float,
    val outgoing: Float,
)

/** One bounded shot from the real phrase clock. No wall-time easing, extrapolated beats, or timers. */
internal fun kineticCinemaPose(
    atMs: Long,
    startMs: Long,
    lineDuration: Long,
    viewport: IntSize,
    move: KineticCinemaMove,
    side: Float,
): KineticCinemaPose {
    val duration = minOf(move.durationMs, (lineDuration / 2L).coerceAtLeast(1L))
    val t = ((atMs - startMs) / duration.toFloat()).coerceIn(0f, 1f)
    if (t >= 1f) return KineticCinemaPose(Offset.Zero, 0f, 0f, 0f, 1f, 0f, 0f)
    val ease = t * t * (3f - 2f * t)
    val turn = 1f - ease
    val overshoot = sin(PI * ease).toFloat().coerceAtLeast(0f)
    val sign = if (side < 0f) -1f else 1f
    val lift = move == KineticCinemaMove.Lift
    return KineticCinemaPose(
        offset = Offset(
            sign * viewport.width * (if (lift) .064f else .134f) * turn,
            viewport.height * (if (lift) .119f else -.042f) * turn,
        ),
        yaw = sign * (if (lift) 21f else 33f) * turn,
        pitch = (if (lift) 23f else -9f) * turn,
        roll = sign * (if (lift) -6f else 6f) * turn,
        scale = 1f - .16f * turn + .075f * overshoot,
        dolly = turn,
        outgoing = (1f - t * 3f).coerceIn(0f, 1f),
    )
}

/** Bound live type, not its decorative background. Perspective slack pairs with a distant camera. */
internal fun kineticCinemaFit(
    pose: KineticCinemaPose,
    viewport: IntSize,
    extent: Offset,
    wholeLine: Boolean,
): KineticCinemaPose {
    if (wholeLine) return pose.copy(offset = Offset.Zero, yaw = 0f, pitch = 0f, roll = 0f, scale = 1f)
    val roll = abs(pose.roll) * (PI / 180).toFloat()
    val perspective = 1f + abs(pose.yaw) * .0025f + abs(pose.pitch) * .0025f
    val x = (extent.x + extent.y * roll).coerceAtLeast(1f) * perspective
    val y = (extent.y + extent.x * roll).coerceAtLeast(1f) * perspective
    val maxWidth = viewport.width * .464f
    val maxHeight = viewport.height * .464f
    val scale = minOf(pose.scale, maxWidth / x, maxHeight / y)
    val limitX = (maxWidth - x * scale).coerceAtLeast(0f)
    val limitY = (maxHeight - y * scale).coerceAtLeast(0f)
    return pose.copy(
        offset = Offset(pose.offset.x.coerceIn(-limitX, limitX), pose.offset.y.coerceIn(-limitY, limitY)),
        scale = scale,
    )
}

@Composable
internal fun KineticCinemaShot(
    scene: KineticScene,
    outgoing: KineticScene?,
    phraseStartMs: Long,
    phraseDuration: Long,
    move: KineticCinemaMove,
    side: Float,
    viewport: IntSize,
    position: State<Long>,
    options: KineticMotionOptions,
    beatSignal: KineticBeatSignal?,
    foreground: Color,
    accent: Color,
    inGap: Boolean,
    gapEnd: Long?,
    gapNextStart: Long?,
) {
    val farCamera = maxOf(viewport.width, viewport.height) * 4f
    // Graphics and paint read a shared snapshot in their own phases, without composing per frame.
    val flight = remember(scene, phraseStartMs, phraseDuration, move, side, viewport, position) {
        derivedStateOf { kineticCinemaPose(position.value, phraseStartMs, phraseDuration, viewport, move, side) }
    }
    val fit = remember(scene, viewport, flight) {
        val cx = viewport.width / 2f
        val cy = viewport.height / 2f
        var x = 0f
        var y = 0f
        for (glyph in scene.glyphs) {
            x = maxOf(x, cx - glyph.origin.x, glyph.origin.x + glyph.layout.size.width - cx)
            y = maxOf(y, cy - glyph.origin.y, glyph.origin.y + glyph.layout.size.height - cy)
        }
        val extent = Offset(x, y)
        derivedStateOf { kineticCinemaFit(flight.value, viewport, extent, scene.wholeLine) }
    }
    // A far spot, midground aperture, and foreground rails travel at distinct rates.
    // No extra lyric texture, offscreen blur, per-frame shaping, or unbounded panels.
    Canvas(Modifier.fillMaxSize().testTag("bg-kinetic-cinema")) {
        val pose = flight.value
        val w = size.width
        val h = size.height
        val center = Offset(w * .5f, h * .50f)
        val far = center + Offset(pose.offset.x * -.44f, pose.offset.y * -.33f - h * .05f)
        val middle = center + Offset(pose.offset.x * -.82f, pose.offset.y * -.75f)
        val near = center + Offset(pose.offset.x * -1.35f, pose.offset.y * -1.16f)
        val glow = w * (.42f + .07f * pose.dolly)
        for (i in 8 downTo 1) {
            drawCircle(accent.copy(alpha = .013f + (8 - i) * .004f), glow * i / 8f, far)
        }
        drawCircle(accent.copy(alpha = .20f), w * .123f, far + Offset(0f, -h * .234f), style = Stroke(w * .0032f))
        val flare = .08f + .11f * pose.dolly
        for (sideIndex in 0..1) {
            val v = if (sideIndex == 0) -1f else 1f
            val end = middle + Offset(v * w * .37f, -h * .31f + v * pose.roll * h * .004f)
            val elbow = end + Offset(-v * w * .075f, 0f)
            val bottom = near + Offset(v * w * .49f, h * .39f)
            drawLine(accent.copy(alpha = flare + .04f), end, elbow, w * .004f)
            drawLine(accent.copy(alpha = flare + .04f), end, end + Offset(0f, h * .043f), w * .004f)
            val slit = near + Offset(v * w * .39f, h * .255f)
            drawLine(accent.copy(alpha = flare), bottom, slit, w * .004f)
            drawLine(accent.copy(alpha = flare * .55f), slit, far + Offset(v * w * .22f, h * .12f), w * .003f)
        }
    }
    val shouldDrawOutgoing = remember(outgoing, flight) {
        derivedStateOf { outgoing != null && flight.value.outgoing > 0f }
    }
    if (shouldDrawOutgoing.value && outgoing != null) key(outgoing.index) {
        val scratch = remember { KineticDrawScratch() }
        Canvas(Modifier.fillMaxSize().graphicsLayer {
            val p = flight.value
            val progress = 1f - p.outgoing
            translationX = -side * viewport.width * (.14f + progress * .08f)
            translationY = -viewport.height * (.19f + progress * .14f)
            val scale = .68f - .20f * progress
            scaleX = scale
            scaleY = scale
            rotationY = -side * (27f + 22f * progress)
            rotationX = -10f - 16f * progress
            rotationZ = -side * 8f * progress
            cameraDistance = farCamera
            alpha = .28f * p.outgoing
        }) {
            drawKineticScene(
                scene = outgoing,
                atMs = position.value,
                motion = options,
                beatSignal = null,
                foreground = foreground,
                accent = accent,
                accentEnabled = false,
                scratch = scratch,
                sourceOnly = true,
            )
        }
    }
    key(scene.index) {
        val scratch = remember { KineticDrawScratch() }
        Canvas(Modifier.fillMaxSize().graphicsLayer {
            val pose = fit.value
            translationX = pose.offset.x
            translationY = pose.offset.y
            rotationY = pose.yaw
            rotationX = pose.pitch
            rotationZ = pose.roll
            scaleX = pose.scale
            scaleY = pose.scale
            cameraDistance = farCamera
            alpha = if (inGap) kineticGapDisplayAlpha(position.value, gapEnd, gapNextStart, options) else 1f
        }) {
            drawKineticScene(
                scene = scene,
                atMs = position.value,
                motion = options,
                beatSignal = beatSignal,
                foreground = foreground,
                accent = accent,
                accentEnabled = !inGap,
                scratch = scratch,
                sourceOnly = true,
            )
        }
    }
}
