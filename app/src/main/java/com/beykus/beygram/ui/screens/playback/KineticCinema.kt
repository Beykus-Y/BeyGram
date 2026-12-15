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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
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
        outgoing = (1f - t * 2.45f).coerceIn(0f, 1f),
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

private fun DrawScope.drawCinemaPlane(path: Path, brush: Brush, a: Offset, b: Offset, c: Offset, d: Offset) {
    path.reset()
    path.moveTo(a.x, a.y)
    path.lineTo(b.x, b.y)
    path.lineTo(c.x, c.y)
    path.lineTo(d.x, d.y)
    path.close()
    drawPath(path, brush)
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
    // Planes do not compete with type. A soft far field, a recessed split aperture, then
    // a nearer edge move at three distinct rates; the distant field stays continuous.
    val stagePath = remember { Path() }
    val tint = remember(accent, viewport) {
        Brush.linearGradient(
            0f to Color.Transparent,
            .40f to accent.copy(alpha = .085f),
            .77f to accent.copy(alpha = .24f),
            1f to Color.Transparent,
            start = Offset(0f, viewport.height * .15f),
            end = Offset(viewport.width * .9f, viewport.height * .93f),
        )
    }
    val atmosphere = remember(accent, viewport) {
        Brush.radialGradient(
            0f to accent.copy(alpha = .29f),
            .47f to accent.copy(alpha = .12f),
            1f to Color.Transparent,
            center = Offset(viewport.width * .62f, viewport.height * .42f),
            radius = viewport.height * .52f,
        )
    }
    Canvas(Modifier.fillMaxSize().testTag("bg-kinetic-cinema")) {
        val pose = flight.value
        val w = size.width
        val h = size.height
        val far = Offset(pose.offset.x * -.38f, pose.offset.y * -.27f)
        val middle = Offset(pose.offset.x * -.82f, pose.offset.y * -.64f)
        val near = Offset(pose.offset.x * -1.32f, pose.offset.y * -1.20f)
        val perspective = pose.roll * (.004f + pose.dolly * .006f) * h

        translate(far.x, far.y) {
            drawRect(brush = atmosphere, topLeft = Offset(-w, -h), size = this.size * 3f)
        }
        // Open centre and broken edges let the brightest foreground card pass behind the line.
        val upperLeft = Offset(-w * .27f, h * .21f + perspective) + middle
        val upperRight = Offset(w * .92f, h * .35f - perspective) + middle
        val upperNotch = Offset(w * .69f, h * .18f - perspective) + middle
        val upperTop = Offset(-w * .27f, h * .06f + perspective) + middle
        drawCinemaPlane(stagePath, tint, upperLeft, upperRight, upperNotch, upperTop)
        val lowerLeft = Offset(w * .08f, h * .65f + perspective) + near
        val lowerRight = Offset(w * 1.16f, h * .78f - perspective) + near
        val lowerCorner = Offset(w * 1.16f, h * .97f - perspective) + near
        val lowerNotch = Offset(w * .29f, h * .81f + perspective) + near
        drawCinemaPlane(stagePath, tint, lowerLeft, lowerRight, lowerCorner, lowerNotch)
        drawLine(accent.copy(alpha = .27f), upperLeft, upperRight, w * .0028f)
        drawLine(accent.copy(alpha = .30f), lowerLeft, lowerRight, w * .0032f)
        drawLine(accent.copy(alpha = .12f), lowerLeft, lowerNotch, w * .0024f)
    }
    val verticalExtents = remember(scene, outgoing, viewport) {
        val mid = viewport.height / 2f
        fun radius(value: KineticScene?) = value?.glyphs?.maxOfOrNull {
            maxOf(mid - it.origin.y, it.origin.y + it.layout.size.height - mid)
        } ?: 0f
        radius(scene) to radius(outgoing)
    }
    val shouldDrawOutgoing = remember(outgoing, flight, fit, verticalExtents, viewport) {
        derivedStateOf {
            val p = fit.value
            val h = viewport.height
            val margin = h * .012f
            val nextTop = p.offset.y - (verticalExtents.first + viewport.width * .057f) * p.scale * 1.12f
            val oldBottom = -h * .19f + (verticalExtents.second + viewport.width * .07f) * .79f
            outgoing != null && flight.value.outgoing > 0f && nextTop - oldBottom > margin
        }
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
            alpha = .30f * p.outgoing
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
