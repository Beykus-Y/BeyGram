package com.beykus.beygram.ui.screens.playback

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Art direction is separate from movement intensity, camera and the source of lyric timing. */
internal enum class KineticDirection { Studio, Ink, Pulse }

/** Studio retains its original estimated choreography. Ink/Pulse never aim at guessed words. */
internal fun KineticDirection.canFollowWords(sourceWords: Boolean): Boolean =
    this == KineticDirection.Studio || sourceWords

/**
 * Bound the settled focus before interpolating the camera. The outer world layer scales
 * about the viewport centre; its pan is also multiplied by zoom, but not by placement
 * scale. Reserve room for both neighbouring words and the italic overhang. Since the
 * reveal monotonically reduces zoom and offset, its intermediate poses fit as well.
 */
internal class KineticPhraseFrame(private val center: Offset, private val extent: Offset) {
    private val limit = minOf(
        center.x * 0.90f / extent.x.coerceAtLeast(1f),
        center.y * 0.90f / extent.y.coerceAtLeast(1f),
    ).coerceAtLeast(1f)

    fun zoom(request: Float): Float = request.coerceIn(1f, limit)

    fun focus(request: Offset, zoom: Float): Offset {
        val x = (center.x * 0.96f / zoom - extent.x).coerceAtLeast(0f)
        val y = (center.y * 0.96f / zoom - extent.y).coerceAtLeast(0f)
        return Offset(
            request.x.coerceIn(center.x - x, center.x + x),
            request.y.coerceIn(center.y - y, center.y + y),
        )
    }
}

internal fun kineticDirectionFromPreference(value: String?): KineticDirection =
    KineticDirection.entries.firstOrNull { it.name == value } ?: KineticDirection.Studio

internal fun kineticArtStyle(
    direction: KineticDirection,
    seed: Int,
    section: KineticSection,
): KineticSceneStyle = when (direction) {
    KineticDirection.Studio -> kineticSceneStyle(seed, section)
    KineticDirection.Ink -> KineticSceneStyle(
        main = KineticTypeSpec(KineticTypeface.Serif, FontWeight.Medium),
        accent = KineticTypeSpec(KineticTypeface.Serif, FontWeight.Bold, italic = true),
        outlineWords = false,
        transition = if (seed % 2 == 0) KineticTransition.Lift else KineticTransition.Crossfade,
    )
    KineticDirection.Pulse -> KineticSceneStyle(
        main = KineticTypeSpec(KineticTypeface.Display, FontWeight.Black, trackingSp = -0.5f),
        accent = KineticTypeSpec(KineticTypeface.Display, FontWeight.Black, trackingSp = -0.7f),
        outlineWords = false,
        transition = if (seed % 2 == 0) KineticTransition.PushZoom else KineticTransition.Tilt,
    )
}

internal fun kineticArtComposition(
    direction: KineticDirection,
    seed: Int,
    count: Int,
    section: KineticSection,
    refrainAware: Boolean,
): KineticComposition {
    if (direction == KineticDirection.Studio) return kineticComposition(seed, count, section, refrainAware)
    if (count < 2) return KineticComposition.Hero
    // Measured, unrotated slots keep the ink line and pulse plates inside their own word.
    return when (direction) {
        KineticDirection.Ink -> if (seed % 2 == 0) KineticComposition.Hero else KineticComposition.Stack
        KineticDirection.Pulse -> if (seed % 2 == 0) KineticComposition.Diagonal else KineticComposition.Tower
        KineticDirection.Studio -> error("handled above")
    }
}

/** Do not jump across an instrumental row or tease text across a long instrumental gap. */
internal fun kineticPreviewAllowed(now: KineticPhrase, next: KineticPhrase): Boolean =
    next.index == now.index + 1 && next.lineIndex - now.lineIndex in 0..1 &&
        next.startMs - now.endMs in 0L..1_200L && next.text.isNotBlank()

/** No decorative sweep on approximate timings, a gap, pause beyond a cue, or a stale word. */
internal fun kineticInkProgress(cue: KineticCue, atMs: Long): Float {
    val start = cue.startMs ?: return 0f
    val end = cue.endMs ?: return 0f
    if (start < 0L || end <= start || atMs < start || atMs >= end) return 0f
    return (atMs - start).toFloat() / (end - start)
}

/** Called inside the same local transform as the measured text. Does not shape or allocate paths. */
internal fun DrawScope.drawDirectedGlyph(
    direction: KineticDirection,
    glyph: KineticGlyphs,
    atMs: Long,
    animated: Boolean,
    highlight: Boolean,
    foreground: Color,
    accent: Color,
    alpha: Float,
) {
    val width = glyph.layout.size.width.toFloat()
    val height = glyph.layout.size.height.toFloat()
    if (width <= 0f || height <= 0f) return
    if (!highlight) {
        drawText(glyph.layout, color = foreground, topLeft = glyph.origin, alpha = alpha)
        return
    }
    val ink = lerp(foreground, accent, 0.45f)
    when (direction) {
        KineticDirection.Studio -> error("Studio has a separate outline pass")
        KineticDirection.Ink -> {
            drawText(glyph.layout, color = ink, topLeft = glyph.origin, alpha = alpha)
            val stroke = height * 0.045f
            val progress = if (animated) kineticInkProgress(glyph.cue, atMs) else 1f
            val origin = glyph.origin + Offset(0f, height - stroke)
            drawRoundRect(accent, origin, Size(width, stroke), CornerRadius(stroke), alpha = alpha * 0.20f)
            drawRoundRect(accent, origin, Size(width * progress, stroke), CornerRadius(stroke), alpha = alpha)
        }
        KineticDirection.Pulse -> {
            val settle = if (animated) kineticEntrance(atMs, glyph.cue.startMs ?: atMs, 145L) else 1f
            val inset = height * 0.06f * (1f - settle)
            val side = minOf(4.dp.toPx(), glyph.origin.x, size.width - glyph.origin.x - width)
                .coerceAtLeast(0f)
            drawRoundRect(
                color = ink,
                topLeft = glyph.origin + Offset(-side, inset),
                size = Size(width + 2f * side, height - 2f * inset),
                cornerRadius = CornerRadius(height * 0.14f),
                alpha = alpha,
            )
            val paper = if (ink.luminance() > 0.179f) Color.Black else Color.White
            drawText(glyph.layout, color = paper, topLeft = glyph.origin, alpha = alpha)
        }
    }
}
