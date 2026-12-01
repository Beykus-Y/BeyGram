package com.beykus.beygram.ui.screens.playback

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.drawText
import com.beykus.beygram.media.bgbeat.BgBeatAnalysis
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

internal data class KineticMotionOptions(
    val style: LyricsMotionStyle = LyricsMotionStyle.Calm,
    val followCamera: Boolean = false,
    val reactToMusic: Boolean = false,
    val reducedMotion: Boolean = false,
    val targetFps: Int = 60,
    val powerSaver: Boolean = false,
    val diagnostics: Boolean = false,
) {
    val frameRate: Int get() = if (powerSaver || reducedMotion) 30 else targetFps
}

/** Read-only projection of already completed BG Beat analysis. */
internal class KineticBeatSignal(analysis: BgBeatAnalysis) {
    private val trusted = if (analysis.analyzed && analysis.beatPhaseConfidence >= 0.6f) {
        analysis.beats.filter { !it.extrapolated && it.confidence >= 0.6f && it.time.isFinite() && it.time >= 0.0 }
            .sortedBy { it.time }
    } else {
        emptyList()
    }
    private val beatTimes = LongArray(trusted.size) { (trusted[it].time * 1_000.0).toLong() }
    private val strengths = FloatArray(trusted.size) {
        trusted[it].strength.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f
    }
    val fast: Boolean = analysis.analyzed && analysis.tempoStable && analysis.bpmConfidence >= 0.65f && analysis.bpm >= 125.0

    fun pulseAt(positionMs: Long): Float {
        val lookup = beatTimes.binarySearch(positionMs)
        val index = if (lookup >= 0) lookup else -lookup - 2
        if (index < 0) return 0f
        val age = positionMs - beatTimes[index]
        if (age >= 180L) return 0f
        return strengths[index] * (1f - age / 180f)
    }
}

internal fun kineticEntrance(atMs: Long, startMs: Long, durationMs: Long): Float {
    val fraction = ((atMs - startMs) / durationMs.toFloat()).coerceIn(0f, 1f)
    return 1f - (1f - fraction) * (1f - fraction)
}

internal fun DrawScope.drawKineticScene(
    scene: KineticScene,
    atMs: Long,
    motion: KineticMotionOptions,
    beatSignal: KineticBeatSignal?,
    foreground: Color,
    accent: Color,
) {
    val animated = !motion.reducedMotion && motion.style != LyricsMotionStyle.Calm
    if (!animated) {
        for (glyph in scene.glyphs) {
            val color = if (scene.glyphs.size > 1 && glyph.cue.isVocalAt(atMs)) accent else foreground
            drawText(glyph.layout, color = color, topLeft = glyph.origin)
        }
        return
    }
    val pulse = beatSignal?.pulseAt(atMs) ?: 0f
    val energetic = motion.style == LyricsMotionStyle.Dynamic || beatSignal?.fast == true
    val focused = scene.glyphs.lastOrNull { it.cue.isVocalAt(atMs) }
    val cameraPan = if (motion.followCamera && focused != null) {
        val start = focused.cue.startMs ?: atMs
        val pan = (center - focused.center) * (0.18f * kineticEntrance(atMs, start, 190L))
        Offset(pan.x.coerceIn(-size.width * .035f, size.width * .035f), pan.y.coerceIn(-size.height * .035f, size.height * .035f))
    } else {
        Offset.Zero
    }
    val cameraZoom = if (motion.followCamera) 0.92f + 0.04f * pulse else 1f
    withTransform({
        if (cameraZoom != 1f) scale(cameraZoom, cameraZoom, center)
        if (cameraPan != Offset.Zero) translate(cameraPan.x, cameraPan.y)
    }) {
        for ((index, glyph) in scene.glyphs.withIndex()) {
            val cue = glyph.cue
            val vocal = cue.isVocalAt(atMs)
            val color = if (scene.glyphs.size > 1 && vocal) accent else foreground
            val start = cue.startMs ?: atMs
            val entry = kineticEntrance(atMs, start, if (energetic) 110L else 220L)
            val rotation = if (energetic && index % 2 == 0) (1f - entry) * -6f else (1f - entry) * 3f
            val glyphScale = minOf(0.94f + 0.06f * entry, safeRotationScale(glyph, rotation))
            val alpha = 0.62f + 0.38f * entry
            withTransform({
                if (rotation != 0f) rotate(rotation, glyph.center)
                if (glyphScale != 1f) scale(glyphScale, glyphScale, glyph.center)
            }) {
                drawText(glyph.layout, color = color, topLeft = glyph.origin, alpha = alpha)
            }
        }
    }
}

private val KineticGlyphs.center: Offset
    get() = origin + Offset(layout.size.width / 2f, layout.size.height / 2f)

private fun KineticCue.isVocalAt(positionMs: Long): Boolean =
    startMs != null && endMs != null && positionMs >= startMs && positionMs < endMs

/** Keep the turned glyph within the rectangle reserved by the layout. */
private fun safeRotationScale(glyph: KineticGlyphs, degrees: Float): Float {
    if (degrees == 0f) return 1f
    val width = glyph.layout.size.width.toFloat()
    val height = glyph.layout.size.height.toFloat()
    val radians = degrees * (PI / 180.0)
    val cosine = abs(cos(radians)).toFloat()
    val sine = abs(sin(radians)).toFloat()
    return minOf(width / (width * cosine + height * sine), height / (width * sine + height * cosine))
}
