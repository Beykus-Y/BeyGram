package com.beykus.beygram.ui.screens.playback

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.IntSize
import com.beykus.beygram.media.bgbeat.BgBeatAnalysis
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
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
    val direction: KineticDirection = KineticDirection.Studio,
    val cinemaCamera: Boolean = false,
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

internal fun kineticAccentMix(atMs: Long, startMs: Long): Float =
    ((atMs - startMs) / 90f).coerceIn(0f, 1f)

internal fun kineticOutlineFillMix(atMs: Long, startMs: Long): Float =
    ((atMs - startMs) / 110f).coerceIn(0f, 1f)

/** A gentle dim after the source cue ends, without the old snap back to full alpha. */
internal fun kineticAfterEndMultiplier(atMs: Long, endMs: Long): Float =
    1f - 0.28f * ((atMs - endMs) / 260f).coerceIn(0f, 1f)

/**
 * Largest zoom around the scene center that still keeps the measured phrase inside the viewport.
 * A phrase that already touches an edge stays at 1.0 instead of being cropped.
 */
internal fun kineticSafeZoom(
    contentLeft: Float,
    contentRight: Float,
    contentTop: Float,
    contentBottom: Float,
    viewport: IntSize,
    ceiling: Float = 1.15f,
): Float {
    if (viewport.width <= 0 || viewport.height <= 0) return 1f
    val centerX = viewport.width / 2f
    val centerY = viewport.height / 2f
    val distanceX = maxOf(centerX - contentLeft, contentRight - centerX).coerceAtLeast(0f)
    val distanceY = maxOf(centerY - contentTop, contentBottom - centerY).coerceAtLeast(0f)
    val limitX = if (distanceX > 0.01f) centerX / distanceX else ceiling
    val limitY = if (distanceY > 0.01f) centerY / distanceY else ceiling
    return minOf(ceiling, limitX, limitY).coerceAtLeast(1f)
}

internal fun kineticRevealEased(lineProgress: Float): Float {
    val reveal = ((lineProgress.coerceIn(0f, 1f) - 0.45f) / 0.40f).coerceIn(0f, 1f)
    return reveal * reveal * (3f - 2f * reveal)
}

/**
 * A push-in to the key word and a later pull-out that reveals the whole composition.
 * The end of a phrase sits at 1.0, so a seek restores the same pose.
 */
internal fun kineticCameraZoom(
    lineEntry: Float,
    lineProgress: Float,
    wholeLine: Boolean,
    pulse: Float,
    maxZoom: Float,
): Float {
    val base = if (wholeLine) 0.86f else 0.82f
    val ceiling = maxZoom.coerceAtLeast(1f)
    val push = base + (ceiling - base) * lineEntry.coerceIn(0f, 1f)
    val beatLift = 0.012f * pulse.coerceIn(0f, 1f) * (1f - kineticRevealEased(lineProgress))
    return (push - (ceiling - 1f) * kineticRevealEased(lineProgress) + beatLift).coerceIn(base, ceiling)
}

/** Camera focus travel suits compact compositions; asymmetric editorial frames keep their context. */
internal fun kineticCinematicComposition(composition: KineticComposition?): Boolean = when (composition) {
    KineticComposition.Stack,
    KineticComposition.Tilted,
    KineticComposition.Ransom,
    -> true
    else -> false
}

/** How far the active word can be enlarged without leaving the viewport when it is centred. */
internal fun kineticFocusZoom(
    glyphWidth: Float,
    glyphHeight: Float,
    viewport: IntSize,
    ceiling: Float = 1.32f,
): Float {
    if (viewport.width <= 0 || viewport.height <= 0) return 1f
    if (glyphWidth <= 0f || glyphHeight <= 0f) return 1f
    val byWidth = viewport.width * 0.92f / glyphWidth
    val byHeight = viewport.height * 0.78f / glyphHeight
    return minOf(ceiling, byWidth, byHeight).coerceAtLeast(1f)
}

/**
 * The camera banks toward the current focus point. The angle is limited by the measured spare
 * area, so a tight or full-width line is not rotated into the viewport edge.
 */
internal fun kineticCameraRotation(
    focusX: Float,
    sceneCenterX: Float,
    viewportWidth: Int,
    viewportHeight: Int,
    spareX: Float,
    spareY: Float,
    lineProgress: Float,
    energetic: Boolean,
): Float {
    if (viewportWidth <= 0 || viewportHeight <= 0) return 0f
    val normalized = ((focusX - sceneCenterX) / (viewportWidth / 2f)).coerceIn(-1f, 1f)
    val focusTilt = normalized * if (energetic) 4.5f else 3.0f
    val sweep = (lineProgress.coerceIn(0f, 1f) - 0.5f) * 0.8f
    val byHeight = (atan2(spareY.coerceAtLeast(0f), viewportWidth / 2f) * 180.0 / PI).toFloat()
    val byWidth = (atan2(spareX.coerceAtLeast(0f), viewportHeight / 2f) * 180.0 / PI).toFloat()
    val limit = minOf(byHeight, byWidth, 6f).coerceAtLeast(0f)
    return (focusTilt + sweep).coerceIn(-limit, limit)
}

/** Smoothly follows the next word's center without a per-cue reset on rapid phrases. */
internal fun kineticFocus(glyphs: List<KineticGlyphs>, atMs: Long, fallback: Offset): Offset {
    if (glyphs.isEmpty()) return fallback
    val firstStart = glyphs.first().cue.startMs ?: return fallback
    if (atMs <= firstStart) return glyphs.first().center
    for (index in 1 until glyphs.size) {
        val from = glyphs[index - 1].cue.startMs ?: return fallback
        val to = glyphs[index].cue.startMs ?: return fallback
        if (atMs < to && to > from) {
            val fraction = ((atMs - from) / (to - from).toFloat()).coerceIn(0f, 1f)
            val eased = fraction * fraction * (3f - 2f * fraction)
            val previous = glyphs[index - 1].center
            val next = glyphs[index].center
            return Offset(
                previous.x + (next.x - previous.x) * eased,
                previous.y + (next.y - previous.y) * eased,
            )
        }
    }
    return glyphs.last().center
}

internal data class KineticEmphasis(val alpha: Float, val scale: Float, val rotation: Float)

private fun writeKineticEmphasis(
    entry: Float,
    energetic: Boolean,
    wholeLine: Boolean,
    index: Int,
    out: FloatArray,
) {
    val startScale = if (wholeLine) 0.88f else 0.94f
    val startAlpha = if (wholeLine) 0.32f else 0.55f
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

internal fun kineticCueEntryOffset(entry: Float, index: Int, viewport: IntSize): Offset {
    val away = 1f - entry.coerceIn(0f, 1f)
    if (away <= 0f) return Offset.Zero
    val side = if (index % 2 == 0) -1f else 1f
    val depth = 0.55f + 0.15f * (index % 3)
    return Offset(
        side * viewport.width * 0.035f * away,
        viewport.height * 0.045f * away * depth,
    )
}

internal fun kineticMotionActive(motion: KineticMotionOptions): Boolean =
    !motion.reducedMotion && motion.style != LyricsMotionStyle.Calm

/** Colour fades follow the same rule as the rest of the scene; Calm, reduced motion and power saver snap instead. */
internal fun kineticBackdropAnimated(motion: KineticMotionOptions): Boolean =
    kineticMotionActive(motion) && !motion.powerSaver

/** A slow, position-derived drift keeps long lines alive without inventing a second clock. */
internal fun kineticDrift(atMs: Long): Offset {
    val seconds = atMs.coerceAtLeast(0L) / 1_000.0
    return Offset(
        (sin(seconds * 0.55) * 0.012).toFloat(),
        (sin(seconds * 0.37 + 1.2) * 0.008).toFloat(),
    )
}

internal class KineticDrawScratch {
    val emphasis = FloatArray(3)
    val wordMotion = FloatArray(4)
}

internal fun DrawScope.drawKineticScene(
    scene: KineticScene,
    atMs: Long,
    motion: KineticMotionOptions,
    beatSignal: KineticBeatSignal?,
    foreground: Color,
    accent: Color,
    globalAlpha: Float = 1f,
    accentEnabled: Boolean = true,
    extra: KineticSceneTransform = KineticSceneTransform(Offset.Zero, 1f, 0f),
    entryTransition: KineticTransition? = null,
    entryProgress: Float = 1f,
    entryExiting: Boolean = false,
    carryPairs: List<KineticGlyphs?>? = null,
    carryOffsets: List<Offset?>? = null,
    carryProgress: Float = 1f,
    skipCarryKeys: Set<String>? = null,
    skipCarryIndices: Set<Int>? = null,
    scratch: KineticDrawScratch? = null,
    sourceOnly: Boolean = false,
) {
    if (globalAlpha <= 0.001f) return
    val directed = motion.direction != KineticDirection.Studio
    val cuesDriveType = !sourceOnly || scene.sourceWords
    val animated = kineticMotionActive(motion) && (!directed || !motion.powerSaver) && cuesDriveType
    val accentIndex = if (cuesDriveType) scene.glyphs.indexOfLast { it.cue.hasStartedAt(atMs) } else -1
    val newAccentMix = if (accentEnabled && accentIndex >= 0) {
        val start = scene.glyphs[accentIndex].cue.startMs ?: atMs
        kineticAccentMix(atMs, start)
    } else {
        0f
    }
    if (!animated) {
        for (index in scene.glyphs.indices) {
            val glyph = scene.glyphs[index]
            if (directed) {
                drawDirectedGlyph(
                    motion.direction, glyph, atMs, animated = false,
                    highlight = accentEnabled && scene.sourceWords && index == accentIndex && glyph.cue.isVocalAt(atMs),
                    foreground = foreground, accent = accent, alpha = globalAlpha,
                )
                continue
            }
            val mix = if (accentEnabled && index == accentIndex) 1f else 0f
            val color = if (mix > 0f) accent else foreground
            if (glyph.baseRotation != 0f) {
                withTransform({ rotate(glyph.baseRotation, glyph.center) }) {
                    drawText(glyph.layout, color = color, topLeft = glyph.origin, alpha = globalAlpha)
                }
            } else {
                drawText(glyph.layout, color = color, topLeft = glyph.origin, alpha = globalAlpha)
            }
        }
        return
    }
    val pulse = beatSignal?.pulseAt(atMs) ?: 0f
    val energy = beatSignal?.energyAt(atMs) ?: 0f
    val energetic = motion.style == LyricsMotionStyle.Dynamic || beatSignal?.fast == true
    val sceneCenter = center
    val lineStartMs = scene.glyphs.firstOrNull()?.cue?.startMs ?: atMs
    val lineEndMs = scene.glyphs.lastOrNull()?.cue?.endMs ?: (lineStartMs + 4_000L)
    val lineProgress = ((atMs - lineStartMs) / (lineEndMs - lineStartMs).coerceAtLeast(1L).toFloat())
        .coerceIn(0f, 1f)
    val viewportSize = IntSize(size.width.toInt(), size.height.toInt())
    val followWords = motion.followCamera && !motion.powerSaver && motion.direction.canFollowWords(scene.sourceWords)
    val drift = if (followWords) kineticDrift(atMs) else Offset.Zero
    val cameraPan: Offset
    val cameraZoom: Float
    val cameraRotation: Float
    if (followWords) {
        val contentLeft = scene.glyphs.minOfOrNull { it.origin.x } ?: 0f
        val contentRight = scene.glyphs.maxOfOrNull { it.origin.x + it.layout.size.width } ?: size.width
        val contentTop = scene.glyphs.minOfOrNull { it.origin.y } ?: 0f
        val contentBottom = scene.glyphs.maxOfOrNull { it.origin.y + it.layout.size.height } ?: size.height
        val maxZoom = kineticSafeZoom(contentLeft, contentRight, contentTop, contentBottom, viewportSize)
        val cinematicSafeZoom = kineticSafeZoom(
            contentLeft,
            contentRight,
            contentTop,
            contentBottom,
            viewportSize,
            ceiling = 1.35f,
        )
        val activeGlyph = scene.glyphs.getOrNull(accentIndex) ?: scene.glyphs.firstOrNull()
        val cinematic = !scene.wholeLine &&
            kineticCinematicComposition(scene.composition) && scene.glyphs.size >= 4 && activeGlyph != null
        val focusCeiling = if (activeGlyph != null) {
            kineticFocusZoom(
                activeGlyph.layout.size.width.toFloat(),
                activeGlyph.layout.size.height.toFloat(),
                viewportSize,
            )
        } else {
            maxZoom
        }
        val zoomCeiling = if (cinematic) minOf(focusCeiling, cinematicSafeZoom) else maxZoom
        val lineEntry = kineticEntrance(
            atMs,
            if (cinematic) lineStartMs - KINETIC_ENTRY_LEAD_MS else lineStartMs,
            650L,
        )
        val focus = kineticFocus(scene.glyphs, atMs, sceneCenter)
        val easedReveal = kineticRevealEased(lineProgress)
        val zoom = kineticCameraZoom(lineEntry, lineProgress, scene.wholeLine, pulse, zoomCeiling)
        val cinematicStrength = if (cinematic && zoomCeiling > 1.001f) {
            (((zoom - 1f) / (zoomCeiling - 1f)).coerceIn(0f, 1f) * 0.9f)
        } else {
            0f
        }
        val sweep = Offset((lineProgress - 0.5f) * size.width * 0.10f, 0f)
        val zoomedLeft = sceneCenter.x - (sceneCenter.x - contentLeft) * zoom
        val zoomedRight = sceneCenter.x + (contentRight - sceneCenter.x) * zoom
        val zoomedTop = sceneCenter.y - (sceneCenter.y - contentTop) * zoom
        val zoomedBottom = sceneCenter.y + (contentBottom - sceneCenter.y) * zoom
        val spareX = minOf(zoomedLeft, size.width - zoomedRight).coerceAtLeast(0f)
        val spareY = minOf(zoomedTop, size.height - zoomedBottom).coerceAtLeast(0f)
        val panLimitX = if (cinematic) {
            minOf(size.width * 0.30f, spareX * 0.9f)
        } else {
            minOf(size.width * 0.10f, spareX * 0.85f)
        }
        val panLimitY = if (cinematic) {
            minOf(size.height * 0.25f, spareY * 0.9f)
        } else {
            minOf(size.height * 0.10f, spareY * 0.85f)
        }
        val pan = if (cinematic) {
            // Hold the sung word near the centre only while the push-in has real headroom.
            (sceneCenter - focus) * zoom * cinematicStrength * (1f - easedReveal)
        } else {
            (sceneCenter - focus) * 0.32f + sweep
        }
        cameraPan = Offset(
            pan.x.coerceIn(-panLimitX, panLimitX),
            pan.y.coerceIn(-panLimitY, panLimitY),
        )
        cameraZoom = zoom
        cameraRotation = kineticCameraRotation(
            focusX = focus.x,
            sceneCenterX = sceneCenter.x,
            viewportWidth = size.width.toInt(),
            viewportHeight = size.height.toInt(),
            spareX = spareX,
            spareY = spareY,
            lineProgress = lineProgress,
            energetic = energetic,
        )
    } else {
        cameraPan = Offset.Zero
        cameraZoom = 1f
        cameraRotation = 0f
    }
    val totalPan = cameraPan + Offset(drift.x * size.width, drift.y * size.height)
    val emphasis = scratch?.emphasis ?: FloatArray(3)
    val wordMotion = scratch?.wordMotion ?: FloatArray(4)
    withTransform({
        if (extra.offset != Offset.Zero) {
            // Keep the eye on the phrase rather than throwing it half a screen away.
            val travel = when (motion.direction) {
                KineticDirection.Studio -> 1f
                KineticDirection.Ink -> 0.25f
                KineticDirection.Pulse -> 0.46f
            }
            translate(extra.offset.x * travel, extra.offset.y * travel)
        }
        if (extra.rotation != 0f) rotate(extra.rotation, sceneCenter)
        if (extra.scale != 1f) scale(extra.scale, extra.scale, sceneCenter)
        if (cameraRotation != 0f) rotate(cameraRotation, sceneCenter)
        if (cameraZoom != 1f) scale(cameraZoom, cameraZoom, sceneCenter)
        if (totalPan != Offset.Zero) translate(totalPan.x, totalPan.y)
    }) {
        for (index in scene.glyphs.indices) {
            val glyph = scene.glyphs[index]
            if (skipCarryIndices != null && index in skipCarryIndices) continue
            if (skipCarryKeys != null && glyph.carryKey in skipCarryKeys) continue
            val cue = glyph.cue
            val vocal = cue.isVocalAt(atMs)
            val color = when {
                !accentEnabled -> foreground
                index == accentIndex -> lerp(foreground, accent, newAccentMix)
                index == accentIndex - 1 && accentIndex >= 0 -> lerp(foreground, accent, 1f - newAccentMix)
                else -> foreground
            }
            // The new directions use one entrance for a line-only phrase. Internal visual
            // estimates never become a precision sweep or a word-by-word highlight.
            val start = if (directed && !scene.sourceWords) lineStartMs else cue.startMs ?: atMs
            val entry = kineticEntrance(
                atMs,
                start,
                when {
                    scene.wholeLine -> 320L
                    energetic -> 110L + (index % 3) * 20L
                    else -> 200L + (index % 3) * 35L
                },
            )
            writeKineticEmphasis(entry, energetic, scene.wholeLine, index, emphasis)
            val entryOvershoot = if (!scene.wholeLine && entry < 1f) {
                sin(entry.toDouble() * PI).toFloat() * (0.022f + 0.008f * (index % 3))
            } else {
                0f
            }
            val holdSeconds = cue.endMs?.let { ((it - start).coerceAtLeast(0L) / 1000f) } ?: 0f
            val musicalLift = if (vocal && (!directed || scene.sourceWords)) {
                0.018f * pulse + 0.012f * energy + (holdSeconds * 0.018f).coerceAtMost(0.055f)
            } else {
                0f
            }
            val glyphScale = when (motion.direction) {
                KineticDirection.Studio -> minOf(emphasis[1] + musicalLift + entryOvershoot, safeRotationScale(glyph, emphasis[2]))
                KineticDirection.Ink -> 1f
                KineticDirection.Pulse -> (0.82f + 0.16f * entry + musicalLift + entryOvershoot).coerceAtMost(1f)
            }
            val afterEnd = if (directed) 1f else cue.endMs?.let { kineticAfterEndMultiplier(atMs, it) } ?: 1f
            val alpha = emphasis[0] * afterEnd * globalAlpha
            val fillMix = if (scene.style.outlineWords && cue.startMs != null) {
                kineticOutlineFillMix(atMs, cue.startMs)
            } else {
                1f
            }
            val glyphCenter = glyph.center
            val carried = if (!entryExiting && carryPairs != null && carryProgress < 1f) {
                carryPairs.getOrNull(index)
            } else {
                null
            }
            if (carried != null) {
                val away = 1f - carryProgress.coerceIn(0f, 1f)
                val delta = carryOffsets?.getOrNull(index) ?: (carried.center - glyph.center)
                wordMotion[0] = delta.x * away
                wordMotion[1] = delta.y * away
                wordMotion[2] = 0f
                wordMotion[3] = 1f
            } else if (entryTransition != null && entryProgress < 1f) {
                writeKineticWordMotion(
                    transition = entryTransition,
                    progress = entryProgress,
                    index = index,
                    viewport = viewportSize,
                    exiting = entryExiting,
                    out = wordMotion,
                )
                if (directed) {
                    wordMotion[0] *= 0.35f
                    wordMotion[1] *= 0.35f
                }
            } else {
                wordMotion[0] = 0f
                wordMotion[1] = 0f
                wordMotion[2] = 0f
                wordMotion[3] = 1f
            }
            val totalRotation = glyph.baseRotation + (if (directed) 0f else emphasis[2]) + wordMotion[2]
            val totalScale = glyphScale * wordMotion[3]
            val entryOffset = when (motion.direction) {
                KineticDirection.Studio -> kineticCueEntryOffset(entry, index, viewportSize)
                KineticDirection.Ink -> Offset(0f, (1f - entry) * glyph.layout.size.height * 0.14f)
                KineticDirection.Pulse -> Offset.Zero
            }
            withTransform({
                if (totalRotation != 0f) rotate(totalRotation, glyphCenter)
                if (totalScale != 1f) scale(totalScale, totalScale, glyphCenter)
                val offsetX = wordMotion[0] + entryOffset.x
                val offsetY = wordMotion[1] + entryOffset.y
                if (offsetX != 0f || offsetY != 0f) translate(offsetX, offsetY)
            }) {
                if (directed) {
                    drawDirectedGlyph(
                        motion.direction, glyph, atMs, animated = true,
                        highlight = accentEnabled && scene.sourceWords && index == accentIndex && vocal,
                        foreground = foreground, accent = accent, alpha = alpha,
                    )
                } else if (fillMix > 0f) {
                    drawText(
                        textLayoutResult = glyph.layout,
                        color = color,
                        topLeft = glyph.origin,
                        alpha = alpha * fillMix,
                        drawStyle = Fill,
                    )
                }
                if (fillMix < 1f && glyph.outlineLayout != null) {
                    drawText(
                        textLayoutResult = glyph.outlineLayout,
                        color = color,
                        topLeft = glyph.origin,
                        alpha = maxOf(alpha, 0.75f * globalAlpha),
                    )
                }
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









