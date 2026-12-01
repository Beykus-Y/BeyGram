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
    private val loudness = if (analysis.analyzed) {
        analysis.phraseLoudness.filter { it.time.isFinite() && it.time >= 0.0 && it.value in 0f..1f }
            .sortedBy { it.time }
    } else {
        emptyList()
    }
    private val energyTimes = LongArray(loudness.size) { (loudness[it].time * 1_000.0).toLong() }
    private val energyValues = FloatArray(loudness.size) { loudness[it].value }
    val fast: Boolean = analysis.analyzed && analysis.tempoStable && analysis.bpmConfidence >= 0.65f && analysis.bpm >= 125.0

    fun energyAt(positionMs: Long): Float {
        val lookup = energyTimes.binarySearch(positionMs)
        if (lookup >= 0) return energyValues[lookup]
        val next = -lookup - 1
        val prev = next - 1
        if (prev < 0) return 0f
        val age = positionMs - energyTimes[prev]
        if (age >= 8_000L) return 0f
        val current = energyValues[prev]
        val span = if (next < energyTimes.size) energyTimes[next] - energyTimes[prev] else Long.MAX_VALUE
        if (span > 8_000L) return current * (1f - age / 8_000f)
        return current + (energyValues[next] - current) * (age / span.toFloat())
    }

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

internal data class KineticEmphasis(val alpha: Float, val scale: Float, val rotation: Float)

private fun writeKineticEmphasis(
    entry: Float,
    energetic: Boolean,
    wholeLine: Boolean,
    index: Int,
    out: FloatArray,
) {
    val startScale = if (wholeLine) 0.86f else 0.94f
    val startAlpha = if (wholeLine) 0.20f else 0.55f
    out[0] = startAlpha + (1f - startAlpha) * entry
    out[1] = startScale + (1f - startScale) * entry
    out[2] = if (energetic && index % 2 == 0) (1f - entry) * -5f else (1f - entry) * 3.5f
}

/** Pure form used by tests; the draw path writes into a reused array instead. */
internal fun kineticEmphasis(entry: Float, energetic: Boolean, wholeLine: Boolean, index: Int): KineticEmphasis {
    val out = FloatArray(3)
    writeKineticEmphasis(entry, energetic, wholeLine, index, out)
    return KineticEmphasis(out[0], out[1], out[2])
}

internal fun kineticMotionActive(motion: KineticMotionOptions): Boolean =
    !motion.reducedMotion && motion.style != LyricsMotionStyle.Calm

/** A slow, position-derived drift keeps long lines alive without inventing a second clock. */
internal fun kineticDrift(atMs: Long): Offset {
    val seconds = atMs.coerceAtLeast(0L) / 1_000.0
    return Offset(
        (sin(seconds * 0.55) * 0.012).toFloat(),
        (sin(seconds * 0.37 + 1.2) * 0.008).toFloat(),
    )
}

internal fun DrawScope.drawKineticScene(
    scene: KineticScene,
    atMs: Long,
    motion: KineticMotionOptions,
    beatSignal: KineticBeatSignal?,
    foreground: Color,
    accent: Color,
) {
    val animated = kineticMotionActive(motion)
    val accentIndex = scene.glyphs.indexOfLast { it.cue.hasStartedAt(atMs) }
    if (!animated) {
        for (index in scene.glyphs.indices) {
            val glyph = scene.glyphs[index]
            val color = if (index == accentIndex) accent else foreground
            drawText(glyph.layout, color = color, topLeft = glyph.origin)
        }
        return
    }
    val pulse = beatSignal?.pulseAt(atMs) ?: 0f
    val energy = beatSignal?.energyAt(atMs) ?: 0f
    val energetic = motion.style == LyricsMotionStyle.Dynamic || beatSignal?.fast == true
    val sceneCenter = center
    val drift = kineticDrift(atMs)
    val cameraPan: Offset
    val cameraZoom: Float
    if (motion.followCamera) {
        val lineEntry = scene.glyphs.firstOrNull()?.cue?.startMs
            ?.let { kineticEntrance(atMs, it, 420L) } ?: 0f
        // Blend from the previous word to the current one so the camera never jumps between cues.
        val lead = scene.glyphs.getOrNull(accentIndex)
        val trail = scene.glyphs.getOrNull(accentIndex - 1)
        val leadProgress = lead?.cue?.startMs?.let { kineticEntrance(atMs, it, 260L) } ?: 0f
        val from = trail?.center ?: sceneCenter
        val focus = if (lead != null) {
            val leadCenter = lead.center
            Offset(
                from.x + (leadCenter.x - from.x) * leadProgress,
                from.y + (leadCenter.y - from.y) * leadProgress,
            )
        } else {
            sceneCenter
        }
        val pan = (sceneCenter - focus) * 0.15f
        cameraPan = Offset(
            pan.x.coerceIn(-size.width * .035f, size.width * .035f),
            pan.y.coerceIn(-size.height * .035f, size.height * .035f),
        )
        cameraZoom = (0.94f + 0.05f * lineEntry + 0.012f * pulse).coerceAtMost(1f)
    } else {
        cameraPan = Offset.Zero
        cameraZoom = 1f
    }
    val totalPan = cameraPan + Offset(drift.x * size.width, drift.y * size.height)
    val emphasis = FloatArray(3)
    withTransform({
        if (cameraZoom != 1f) scale(cameraZoom, cameraZoom, sceneCenter)
        if (totalPan != Offset.Zero) translate(totalPan.x, totalPan.y)
    }) {
        for (index in scene.glyphs.indices) {
            val glyph = scene.glyphs[index]
            val cue = glyph.cue
            val vocal = cue.isVocalAt(atMs)
            val color = if (index == accentIndex) accent else foreground
            val start = cue.startMs ?: atMs
            val entry = kineticEntrance(
                atMs,
                start,
                when {
                    scene.wholeLine -> 320L
                    energetic -> 110L
                    else -> 220L
                },
            )
            writeKineticEmphasis(entry, energetic, scene.wholeLine, index, emphasis)
            val musicalLift = if (vocal) 0.018f * pulse + 0.012f * energy else 0f
            val glyphScale = minOf(emphasis[1] + musicalLift, safeRotationScale(glyph, emphasis[2]))
            val fade = if (cue.endMs != null && vocal) ((cue.endMs - atMs) / 140f).coerceIn(0f, 1f) else 1f
            val alpha = emphasis[0] * (0.9f + 0.1f * fade)
            val glyphCenter = glyph.center
            withTransform({
                if (emphasis[2] != 0f) rotate(emphasis[2], glyphCenter)
                if (glyphScale != 1f) scale(glyphScale, glyphScale, glyphCenter)
            }) {
                drawText(glyph.layout, color = color, topLeft = glyph.origin, alpha = alpha)
            }
        }
    }
}

private fun KineticCue.isVocalAt(positionMs: Long): Boolean =
    startMs != null && endMs != null && positionMs >= startMs && positionMs < endMs

/** The emphasis stays on the last started cue through short gaps between sung words. */
private fun KineticCue.hasStartedAt(positionMs: Long): Boolean =
    startMs != null && positionMs >= startMs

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
