package com.beykus.beygram.ui.screens.playback

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import com.beykus.beygram.domain.lyrics.RichLyricLine
import java.text.Bidi

internal enum class KineticComposition { Hero, Stack, Zigzag, Tower, Arc, Diagonal, Wave, Split, Editorial, Ribbon, Tilted, Ransom }

internal data class KineticCue(val text: String, val startMs: Long?, val endMs: Long?)

internal data class KineticGlyphs(
    val cue: KineticCue,
    val layout: TextLayoutResult,
    val origin: Offset,
    val outlineLayout: TextLayoutResult? = null,
    val baseRotation: Float = 0f,
) {
    /** Cached so the draw path does not allocate a new Offset per glyph per frame. */
    val center: Offset = origin + Offset(layout.size.width / 2f, layout.size.height / 2f)

    /** Cached word identity for shared-word carry; no per-frame normalisation. */
    val carryKey: String = kineticCarryKey(cue.text)
}

/** Stable row angles for the Tilted composition: a visible editorial slant, not a random wobble. */
private val KINETIC_TILT_DEGREES = floatArrayOf(-4f, 3.5f, -3f, 4f)

private val RANSOM_STYLES = listOf(
    KineticTypeSpec(KineticTypeface.Sans, FontWeight.Bold, trackingSp = -0.2f),
    KineticTypeSpec(KineticTypeface.Display, FontWeight.Black, trackingSp = -0.6f),
    KineticTypeSpec(KineticTypeface.Serif, FontWeight.Bold, italic = true),
    KineticTypeSpec(KineticTypeface.Mono, FontWeight.Bold, trackingSp = -0.4f),
    KineticTypeSpec(KineticTypeface.Cursive, FontWeight.Bold),
)
private val RANSOM_ROTATIONS = floatArrayOf(-6f, 3.5f, -2.5f, 5f, 0f)

internal fun kineticBaseRotation(composition: KineticComposition, tokenIndex: Int): Float =
    if (composition == KineticComposition.Tilted) {
        KINETIC_TILT_DEGREES[(tokenIndex / 2) % KINETIC_TILT_DEGREES.size]
    } else {
        0f
    }

internal fun kineticBaseRotation(composition: KineticComposition, tokenIndex: Int, seed: Int): Float =
    if (composition == KineticComposition.Ransom) {
        kineticRansomRotation(seed, tokenIndex)
    } else {
        kineticBaseRotation(composition, tokenIndex)
    }

internal fun kineticRansomSpec(seed: Int, tokenIndex: Int): KineticTypeSpec =
    RANSOM_STYLES[Math.floorMod(Math.floorDiv(seed, 3) + tokenIndex * 2, RANSOM_STYLES.size)]

internal fun kineticRansomScale(seed: Int, tokenIndex: Int): Float =
    0.70f + 0.12f * Math.floorMod(Math.floorDiv(seed, 5) + tokenIndex * 3, 4)

internal fun kineticRansomRotation(seed: Int, tokenIndex: Int): Float =
    RANSOM_ROTATIONS[Math.floorMod(Math.floorDiv(seed, 7) + tokenIndex * 2, RANSOM_ROTATIONS.size)]

internal data class KineticScene(
    val index: Int,
    val glyphs: List<KineticGlyphs>,
    val seed: Int = 0,
    val wholeLine: Boolean = false,
    val layoutNote: String = "segmented",
    val style: KineticSceneStyle = KineticSceneStyle.Default,
    val composition: KineticComposition? = null,
    val sourceWords: Boolean = false,
)

/** Keep shaping in a full line when source segments divide a word or run right-to-left. */
internal fun kineticCues(line: RichLyricLine): List<KineticCue> {
    val whole = listOf(KineticCue(line.text, line.startMs, line.endMs))
    if (line.words.size !in 2..12 || Bidi.requiresBidi(line.text.toCharArray(), 0, line.text.length)) return whole
    val cues = ArrayList<KineticCue>(line.words.size)
    var cursor = 0
    for (word in line.words) {
        val start = word.startCharIndex
        val end = word.endCharIndexExclusive
        if (start < cursor || end <= start || end > line.text.length) return whole
        if (line.text.substring(cursor, start).any { !it.isWhitespace() }) return whole
        val joinsWithoutSpace = start > 0 &&
            !line.text[start - 1].isWhitespace() &&
            !line.text[start].isWhitespace()
        if (joinsWithoutSpace && !isCjkBoundary(line.text[start - 1], line.text[start])) return whole
        val text = line.text.substring(start, end).trim()
        if (text.isEmpty()) return whole
        cues += KineticCue(text, word.startMs, word.endMs)
        cursor = end
    }
    return if (line.text.substring(cursor).isBlank()) cues else whole
}

/** CJK segments legitimately touch, unlike a Latin syllable split inside one word. */
private fun isCjkBoundary(left: Char, right: Char): Boolean = isCjkOrHangul(left) && isCjkOrHangul(right)

private fun isCjkOrHangul(char: Char): Boolean {
    val code = char.code
    return code in 0x3040..0x30FF ||
        code in 0x3400..0x4DBF ||
        code in 0x4E00..0x9FFF ||
        code in 0xF900..0xFAFF ||
        code in 0xAC00..0xD7AF ||
        code in 0x1100..0x11FF
}

internal fun kineticComposition(
    seed: Int,
    cueCount: Int,
    section: KineticSection = KineticSection.Verse,
    refrainAware: Boolean = false,
): KineticComposition {
    if (cueCount <= 1) return KineticComposition.Hero
    val pool = when {
        !refrainAware -> KineticComposition.entries
        section == KineticSection.Refrain -> REFRAIN_COMPOSITIONS
        else -> VERSE_COMPOSITIONS
    }
    return pool[Math.floorMod(seed, pool.size)]
}

// Tilted appears at positions 0 and 5 in each ten-line pool. Any five consecutive lines
// therefore include visibly rotated rows, without repeating a composition on adjacent lines.
private val VERSE_COMPOSITIONS = listOf(
    KineticComposition.Tilted,
    KineticComposition.Hero,
    KineticComposition.Stack,
    KineticComposition.Ransom,
    KineticComposition.Diagonal,
    KineticComposition.Tilted,
    KineticComposition.Editorial,
    KineticComposition.Ribbon,
    KineticComposition.Zigzag,
    KineticComposition.Wave,
)
private val REFRAIN_COMPOSITIONS = listOf(
    KineticComposition.Tilted,
    KineticComposition.Arc,
    KineticComposition.Tower,
    KineticComposition.Ransom,
    KineticComposition.Split,
    KineticComposition.Tilted,
    KineticComposition.Editorial,
    KineticComposition.Ribbon,
    KineticComposition.Diagonal,
    KineticComposition.Hero,
)

/** Packs measured glyph rectangles into separate rows. Every row has a disjoint vertical slot. */
internal fun kineticPositions(
    composition: KineticComposition,
    metrics: List<IntSize>,
    viewport: IntSize,
    gap: Float,
): List<Offset>? {
    if (metrics.isEmpty()) return null
    val indices = metrics.indices.toList()
    val rows = when (composition) {
        KineticComposition.Hero -> listOf(indices.take(1)) + indices.drop(1).chunked(2)
        KineticComposition.Stack -> indices.chunked(2)
        KineticComposition.Zigzag -> indices.chunked(2)
        KineticComposition.Tower -> indices.chunked(1)
        KineticComposition.Arc -> indices.chunked(3)
        KineticComposition.Diagonal -> indices.chunked(1)
        KineticComposition.Wave -> indices.chunked(2)
        KineticComposition.Split -> {
            val half = (indices.size + 1) / 2
            listOf(indices.take(half), indices.drop(half)).filter { it.isNotEmpty() }
        }
        KineticComposition.Editorial -> listOf(indices.take(1)) + indices.drop(1).chunked(2)
        KineticComposition.Ribbon -> listOf(indices)
        KineticComposition.Tilted -> indices.chunked(2)
        KineticComposition.Ransom -> indices.chunked(2)
    }
    val arcDepth = if (composition == KineticComposition.Arc) gap else 0f
    val waveDepth = if (composition == KineticComposition.Wave) gap * 0.30f else 0f
    val rowDepth = arcDepth + 2f * waveDepth
    val rowGap = when (composition) {
        KineticComposition.Split -> gap * 2.2f
        KineticComposition.Diagonal -> gap * 0.65f
        KineticComposition.Editorial -> gap * 2.4f
        KineticComposition.Tilted -> gap * 2.6f
        KineticComposition.Ransom -> gap * 2.4f
        else -> gap
    }
    val widths = rows.map { row -> row.sumOf { metrics[it].width } + gap * (row.size - 1) }
    val heights = rows.map { row -> row.maxOf { metrics[it].height } + rowDepth }
    val totalHeight = heights.sum() + rowGap * (rows.size - 1)
    val maxWidth = widths.max()
    if (maxWidth > viewport.width || totalHeight > viewport.height) return null
    // Rotated rows need a readable margin so their corners never touch the viewport edge.
    if ((composition == KineticComposition.Tilted || composition == KineticComposition.Ransom) &&
        (maxWidth > viewport.width * 0.9f || totalHeight > viewport.height * 0.9f)
    ) {
        return null
    }

    // The staircase is bounded by the horizontal spare so it can never leave the viewport.
    val stairStep = if (composition == KineticComposition.Diagonal && rows.size > 1) {
        ((viewport.width - maxWidth) * 0.9f / (rows.size - 1)).coerceAtLeast(0f)
    } else {
        0f
    }
    val result = ArrayList<Offset>(metrics.size)
    var top = (viewport.height - totalHeight) / 2f
    for ((rowIndex, row) in rows.withIndex()) {
        val spare = (viewport.width - widths[rowIndex]) / 2f
        val shift = when (composition) {
            KineticComposition.Zigzag -> minOf(gap * 1.8f, spare)
            KineticComposition.Tower -> minOf(gap * 0.9f, spare)
            else -> 0f
        }
        var x = when (composition) {
            KineticComposition.Diagonal -> {
                val centered = (viewport.width - widths[rowIndex]) / 2f
                centered + (rowIndex - (rows.size - 1) / 2f) * stairStep
            }
            KineticComposition.Split -> if (rowIndex == 0) 0f else viewport.width - widths[rowIndex]
            KineticComposition.Editorial -> {
                val inset = minOf(gap * 1.4f, spare)
                val target = if (rowIndex == 0) inset else viewport.width - widths[rowIndex] - inset
                target.coerceIn(0f, (viewport.width - widths[rowIndex]).coerceAtLeast(0f))
            }
            else -> spare + if (rowIndex % 2 == 0) -shift else shift
        }
        for ((column, index) in row.withIndex()) {
            val shapeOffset = when {
                composition == KineticComposition.Arc && row.size == 3 && column != 1 -> arcDepth
                composition == KineticComposition.Wave && row.size == 2 && column == 0 -> waveDepth
                composition == KineticComposition.Wave && row.size == 2 -> -waveDepth
                else -> 0f
            }
            val y = top + shapeOffset
            result += Offset(x, y)
            x += metrics[index].width + gap
        }
        top += heights[rowIndex] + rowGap
    }
    return result
}

internal fun measureKineticScene(
    measurer: TextMeasurer,
    index: Int,
    line: RichLyricLine,
    seed: Int,
    viewport: IntSize,
    style: TextStyle,
    gap: Float,
    section: KineticSection = KineticSection.Verse,
    refrainAware: Boolean = false,
    strokeWidthPx: Float = 2f,
): KineticScene? = measureKineticCuesScene(
    measurer = measurer,
    index = index,
    text = line.text,
    cues = kineticCues(line),
    startMs = line.startMs,
    endMs = line.endMs,
    seed = seed,
    viewport = viewport,
    style = style,
    gap = gap,
    section = section,
    refrainAware = refrainAware,
    strokeWidthPx = strokeWidthPx,
)

internal fun measureKineticPhraseScene(
    measurer: TextMeasurer,
    phrase: KineticPhrase,
    seed: Int,
    viewport: IntSize,
    style: TextStyle,
    gap: Float,
    section: KineticSection = KineticSection.Verse,
    refrainAware: Boolean = false,
    strokeWidthPx: Float = 2f,
    direction: KineticDirection = KineticDirection.Studio,
): KineticScene? = measureKineticCuesScene(
    direction = direction,
    sourceWords = !phrase.estimatedWords && phrase.cues.size > 1,
    measurer = measurer,
    index = phrase.index,
    text = phrase.text,
    cues = phrase.cues,
    startMs = phrase.startMs,
    endMs = phrase.endMs,
    seed = seed,
    viewport = viewport,
    style = style,
    gap = gap,
    section = section,
    refrainAware = refrainAware,
    strokeWidthPx = strokeWidthPx,
)

private fun measureKineticCuesScene(
    measurer: TextMeasurer,
    index: Int,
    text: String,
    cues: List<KineticCue>,
    startMs: Long?,
    endMs: Long?,
    seed: Int,
    viewport: IntSize,
    style: TextStyle,
    gap: Float,
    section: KineticSection,
    refrainAware: Boolean,
    strokeWidthPx: Float,
    direction: KineticDirection = KineticDirection.Studio,
    sourceWords: Boolean = false,
): KineticScene? {
    if (viewport.width <= 0 || viewport.height <= 0 || text.isBlank() || cues.isEmpty()) return null
    val sceneStyle = kineticArtStyle(direction, seed, section)
    val glyphSafeStyle = if (sceneStyle.accent.typeface == KineticTypeface.Cursive && text.hasNonCursiveScript()) {
        sceneStyle.copy(
            accent = KineticTypeSpec(KineticTypeface.Serif, FontWeight.Black, italic = true),
        )
    } else {
        sceneStyle
    }
    val effectiveStyle = if (glyphSafeStyle.outlineWords && text.hasColorGlyphRisk()) {
        glyphSafeStyle.copy(outlineWords = false)
    } else {
        glyphSafeStyle
    }
    if (cues.size > 1) {
        val attempts = when (direction) {
            KineticDirection.Studio -> SEGMENTED_ATTEMPTS
            KineticDirection.Ink -> INK_ATTEMPTS
            KineticDirection.Pulse -> PULSE_ATTEMPTS
        }
        for (attempt in attempts) {
            measureSegmented(
                measurer, index, cues, seed, viewport, style, gap, section, refrainAware, attempt, effectiveStyle, strokeWidthPx,
                direction, sourceWords,
            )?.let { return it }
        }
    }
    return measureWholeLine(
        measurer, index, text, startMs, endMs, seed, viewport, style, gap, effectiveStyle, strokeWidthPx,
    )
}

/** Colour emoji and joined glyphs are not guaranteed to stroke; keep them filled. */
private fun String.hasColorGlyphRisk(): Boolean =
    any { it.isSurrogate() || it == '\u200D' || it == '\uFE0F' }

/** The system cursive face is usually Latin-only; fall back to a serif accent for Cyrillic and CJK. */
private fun String.hasNonCursiveScript(): Boolean =
    any { it.code in 0x0400..0x04FF || isCjkOrHangul(it) }

private fun measureSegmented(
    measurer: TextMeasurer,
    index: Int,
    cues: List<KineticCue>,
    seed: Int,
    viewport: IntSize,
    style: TextStyle,
    gap: Float,
    section: KineticSection,
    refrainAware: Boolean,
    attempt: SegmentedAttempt,
    sceneStyle: KineticSceneStyle,
    strokeWidthPx: Float,
    direction: KineticDirection,
    sourceWords: Boolean,
): KineticScene? {
    val composition = kineticArtComposition(direction, seed, cues.size, section, refrainAware)
    val nonCursive = cues.any { it.text.hasNonCursiveScript() }
    val layouts = cues.mapIndexed { tokenIndex, cue ->
        val ransom = composition == KineticComposition.Ransom
        val editorialLead = composition == KineticComposition.Editorial && tokenIndex == 0
        val editorialSupport = composition == KineticComposition.Editorial && tokenIndex > 0
        val hero = composition == KineticComposition.Hero && tokenIndex == 0
        val ransomSpec = if (ransom) kineticRansomSpec(seed, tokenIndex) else null
        val spec = when {
            ransomSpec != null && ransomSpec.typeface == KineticTypeface.Cursive && nonCursive ->
                KineticTypeSpec(KineticTypeface.Serif, FontWeight.Black, italic = true)
            ransomSpec != null -> ransomSpec
            editorialLead || hero -> sceneStyle.accent
            else -> sceneStyle.main
        }
        val factor = when {
            ransom -> kineticRansomScale(seed, tokenIndex)
            editorialLead -> 1.42f
            editorialSupport -> 0.62f
            hero -> 1.28f
            else -> 1f
        }
        val sizedStyle = style.copy(
            fontFamily = spec.family,
            fontWeight = spec.weight,
            fontStyle = spec.fontStyle,
            letterSpacing = spec.trackingSp.sp,
            fontSize = style.fontSize * attempt.scale * factor,
            textAlign = TextAlign.Center,
        )
        val stroke = if (sceneStyle.outlineWords) {
            strokeWidthPx * (sizedStyle.fontSize.value / style.fontSize.value)
        } else {
            null
        }
        measureSegment(measurer, cue.text, sizedStyle, stroke)
    }
    val positions = kineticPositions(composition, layouts.map { it.first.size }, viewport, gap) ?: return null
    return KineticScene(
        index = index,
        glyphs = cues.indices.map {
            KineticGlyphs(
                cue = cues[it],
                layout = layouts[it].first,
                origin = positions[it],
                outlineLayout = layouts[it].second,
                baseRotation = kineticBaseRotation(composition, it, seed),
            )
        },
        seed = seed,
        wholeLine = false,
        layoutNote = "segmented-${composition.name.lowercase()}-${attempt.label}-${sceneStyle.main.typeface.name.lowercase()}",
        style = sceneStyle,
        composition = composition,
        sourceWords = sourceWords,
    )
}

private fun measureSegment(
    measurer: TextMeasurer,
    text: String,
    style: TextStyle,
    strokeWidthPx: Float?,
): Pair<TextLayoutResult, TextLayoutResult?> {
    val fill = measurer.measure(AnnotatedString(text), style = style, maxLines = 1, softWrap = false)
    val outline = strokeWidthPx?.let {
        measurer.measure(
            AnnotatedString(text),
            style = style.copy(drawStyle = Stroke(width = it)),
            maxLines = 1,
            softWrap = false,
        )
    }
    return fill to outline
}

/**
 * A line without usable word boundaries, or one whose segmented layout does not fit, is measured as one
 * readable block. Wrapping and a bounded font reduction keep it on the Canvas and animated at line timing;
 * no word cue is invented for it.
 */
private fun measureWholeLine(
    measurer: TextMeasurer,
    index: Int,
    text: String,
    startMs: Long?,
    endMs: Long?,
    seed: Int,
    viewport: IntSize,
    style: TextStyle,
    gap: Float,
    sceneStyle: KineticSceneStyle,
    strokeWidthPx: Float,
): KineticScene? {
    val maxWidth = viewport.width.coerceAtLeast(1)
    for (attempt in WHOLE_LINE_ATTEMPTS) {
        val spec = sceneStyle.main
        val sizedStyle = style.copy(
            fontFamily = spec.family,
            fontWeight = FontWeight.Black,
            fontStyle = spec.fontStyle,
            letterSpacing = spec.trackingSp.sp,
            fontSize = style.fontSize * attempt.scale,
            textAlign = TextAlign.Center,
        )
        val layout = measurer.measure(
            text = AnnotatedString(text),
            style = sizedStyle,
            overflow = TextOverflow.Visible,
            softWrap = attempt.softWrap,
            maxLines = attempt.maxLines,
            constraints = Constraints(maxWidth = maxWidth),
        )
        if (layout.hasVisualOverflow) continue
        if (layout.size.width > viewport.width || layout.size.height > viewport.height) continue
        val positions = kineticPositions(KineticComposition.Hero, listOf(layout.size), viewport, gap) ?: continue
        val outline = if (sceneStyle.outlineWords) {
            measurer.measure(
                text = AnnotatedString(text),
                style = sizedStyle.copy(drawStyle = Stroke(width = strokeWidthPx * attempt.scale)),
                overflow = TextOverflow.Visible,
                softWrap = attempt.softWrap,
                maxLines = attempt.maxLines,
                constraints = Constraints(maxWidth = maxWidth),
            )
        } else {
            null
        }
        return KineticScene(
            index = index,
            glyphs = listOf(
                KineticGlyphs(
                    cue = KineticCue(text, startMs, endMs),
                    layout = layout,
                    origin = positions.single(),
                    outlineLayout = outline,
                ),
            ),
            seed = seed,
            wholeLine = true,
            layoutNote = "whole-line-${attempt.label}-${spec.typeface.name.lowercase()}",
            style = sceneStyle,
        )
    }
    return null
}

private data class SegmentedAttempt(val scale: Float, val label: String)

private data class WholeLineAttempt(
    val scale: Float,
    val maxLines: Int,
    val softWrap: Boolean,
    val label: String,
)

private val SEGMENTED_ATTEMPTS = listOf(
    SegmentedAttempt(1f, "full"),
    SegmentedAttempt(0.9f, "compact"),
    SegmentedAttempt(0.82f, "dense"),
)

// Use spare space for short lines; every candidate still passes measured bounds.
private val INK_ATTEMPTS = listOf(SegmentedAttempt(1.20f, "ink")) + SEGMENTED_ATTEMPTS
private val PULSE_ATTEMPTS = listOf(SegmentedAttempt(1.40f, "pulse")) + SEGMENTED_ATTEMPTS

private val WHOLE_LINE_ATTEMPTS = listOf(
    WholeLineAttempt(1.28f, 1, false, "hero"),
    WholeLineAttempt(1.08f, 2, true, "wrap2"),
    WholeLineAttempt(0.98f, 3, true, "wrap3"),
    WholeLineAttempt(0.88f, 4, true, "wrap4"),
    WholeLineAttempt(0.78f, 5, true, "wrap5"),
    WholeLineAttempt(0.78f, 7, true, "wrap7"),
    WholeLineAttempt(0.78f, 9, true, "wrap9"),
    WholeLineAttempt(0.72f, 7, true, "small7"),
    WholeLineAttempt(0.72f, 9, true, "small9"),
    WholeLineAttempt(0.66f, 8, true, "tiny8"),
    WholeLineAttempt(0.66f, 10, true, "tiny10"),
    WholeLineAttempt(0.58f, 8, true, "min8"),
    WholeLineAttempt(0.58f, 10, true, "min10"),
    WholeLineAttempt(0.50f, 9, true, "floor9"),
    WholeLineAttempt(0.50f, 10, true, "floor10"),
    WholeLineAttempt(0.45f, 10, true, "last10"),
)

