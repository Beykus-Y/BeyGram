package com.beykus.beygram.domain.lyrics

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

internal data class VocalWord(val text: String, val startMs: Long, val endMs: Long)

internal sealed interface SpeechLyricAlignment {
    data object Confirmed : SpeechLyricAlignment
    data object InsufficientMatch : SpeechLyricAlignment
    data class Adjusted(val document: LyricsDocument) : SpeechLyricAlignment
}

private data class LyricToken(val line: Int, val chars: IntRange, val key: String, val original: LyricWord?)
private data class Anchor(val token: Int, val vocal: Int)
private data class TimeSpan(val start: Long, val end: Long)
private data class TimeMap(val scale: Double, val offset: Double) {
    fun apply(time: Long): Long = (time * scale + offset).roundToLong().coerceAtLeast(0L)
}

private val lyricWord = Regex("[\\p{L}\\p{N}][\\p{L}\\p{M}\\p{N}’']*")
private const val maxAlignmentWords = 1_600

/**
 * Resolve against the supplied audio. The original lyrics document stays with its provider.
 * Uncertain matches leave the original timings available for playback.
 */
internal fun alignSpeechLyrics(
    document: LyricsDocument,
    speech: List<VocalWord>,
    durationMs: Long,
): SpeechLyricAlignment {
    val tokens = document.lines.flatMapIndexed { index, line ->
        if (line.isInstrumental || line.isBackgroundVocal) emptyList() else lyricWord.findAll(line.text).map { match ->
            val timing = line.words.firstOrNull {
                !it.isBackgroundVocal && it.startCharIndex == match.range.first && it.endCharIndexExclusive == match.range.last + 1
            }
            LyricToken(index, match.range, normalized(match.value), timing)
        }.toList()
    }
    val vocals = speech.filter { it.startMs in 0 until it.endMs && it.endMs <= durationMs && normalized(it.text).isNotEmpty() }
    if (tokens.size !in 6..maxAlignmentWords || vocals.size !in 6..maxAlignmentWords ||
        vocals.zipWithNext().any { (left, right) -> left.startMs > right.startMs }
    ) return SpeechLyricAlignment.InsufficientMatch

    var anchors = alignTokens(tokens, vocals, null)
    val map = timeMap(tokens, vocals, anchors)
    if (map != null) anchors = alignTokens(tokens, vocals, map)
    if (anchors.size < maxOf(6, tokens.size * 3 / 5, vocals.size * 2 / 5) ||
        anchors.first().token > tokens.size / 5 || anchors.last().token < tokens.lastIndex - tokens.size / 5 ||
        anchors.none { it.token in tokens.size / 3..tokens.size * 2 / 3 }
    ) return SpeechLyricAlignment.InsufficientMatch

    val reference = anchors.mapNotNull { anchor ->
        tokens[anchor.token].original?.startMs?.let { it to vocals[anchor.vocal].startMs }
    }
    if (document.hasWordTimings && reference.size * 4 >= anchors.size * 3) {
        val rawErrors = reference.map { (old, heard) -> abs(old - heard) }
        if (rawErrors.count { it <= 350 } * 10 >= rawErrors.size * 9) {
            return SpeechLyricAlignment.Confirmed
        }
        val fitted = timeMap(tokens, vocals, anchors)
        if (fitted != null && reference.count { (old, heard) -> abs(fitted.apply(old) - heard) <= 500 } * 10 >= reference.size * 9) {
            return SpeechLyricAlignment.Adjusted(transformTiming(document, fitted, durationMs))
        }
    }

    val spans = arrayOfNulls<TimeSpan>(tokens.size)
    for (anchor in anchors) {
        val word = vocals[anchor.vocal]
        spans[anchor.token] = TimeSpan(word.startMs, word.endMs)
    }
    for ((left, right) in anchors.zipWithNext()) {
        val gap = right.token - left.token - 1
        val start = vocals[left.vocal].endMs
        val end = vocals[right.vocal].startMs
        if (gap !in 1..5 || end - start !in gap * 80L..4_500L) continue
        val replacement = vocals.getOrNull(left.vocal + 1)
        if (gap == 1 && right.vocal == left.vocal + 2 && replacement != null &&
            replacement.startMs >= start && replacement.endMs <= end
        ) {
            spans[left.token + 1] = TimeSpan(replacement.startMs, replacement.endMs)
        } else {
            val weights = (left.token + 1 until right.token).map { tokens[it].key.length.coerceAtLeast(1) }
            val total = weights.sum()
            var used = 0
            weights.forEachIndexed { index, weight ->
                val from = start + (end - start) * used / total
                used += weight
                spans[left.token + index + 1] = TimeSpan(from, start + (end - start) * used / total)
            }
        }
    }

    val lines = document.lines.toMutableList()
    val byLine = tokens.indices.groupBy { tokens[it].line }
    var filledLines = 0
    byLine.forEach { (lineIndex, indices) ->
        val original = document.lines[lineIndex]
        val rebuilt = indices.mapNotNull { index ->
            val span = spans[index] ?: return@mapNotNull null
            val chars = tokens[index].chars
            LyricWord.validated(original.text, span.start, span.end, chars.first, chars.last + 1, original.isBackgroundVocal)
        }
        if (rebuilt.size * 2 > indices.size && rebuilt.zipWithNext().all { (left, right) -> left.endMs <= right.startMs }) {
            lines[lineIndex] = original.copy(startMs = rebuilt.first().startMs, endMs = rebuilt.last().endMs, words = rebuilt)
            filledLines++
        }
    }
    if (filledLines * 4 < byLine.size * 3 || lines.any { it.text.isNotBlank() && it.startMs == null } ||
        lines.mapNotNull { it.startMs }.zipWithNext().any { (left, right) -> left > right }
    ) return SpeechLyricAlignment.InsufficientMatch

    return SpeechLyricAlignment.Adjusted(document.copy(lines = lines, syncMode = LyricsSyncMode.WordSynced))
}

private fun normalized(value: String): String =
    Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFKC)
        .filter { it.isLetterOrDigit() || Character.getType(it) == Character.NON_SPACING_MARK.toInt() }

private fun alignTokens(tokens: List<LyricToken>, vocals: List<VocalWord>, map: TimeMap?): List<Anchor> {
    val width = vocals.size + 1
    val choices = ByteArray((tokens.size + 1) * width)
    var previous = FloatArray(width)
    var current = FloatArray(width)
    val keys = vocals.map { normalized(it.text) }
    for (i in 1..tokens.size) {
        val token = tokens[i - 1]
        val expected = token.original?.startMs?.let { map?.apply(it) }
        for (j in 1..vocals.size) {
            val relative = abs(i.toFloat() / tokens.size - j.toFloat() / vocals.size)
            val distance = expected?.let { abs(it - vocals[j - 1].startMs) } ?: 0L
            val left = current[j - 1]
            val up = previous[j]
            // Skips can cross a repeat, but assignments remain monotonic and fitted timings rule out remote homonyms.
            val diagonal = if (token.key == keys[j - 1] && distance <= 8_000L) {
                previous[j - 1] + 3f - relative * 1.5f - distance / 8_000f
            } else Float.NEGATIVE_INFINITY
            choices[i * width + j] = when {
                diagonal > maxOf(left, up) -> 1
                up >= left -> 2
                else -> 3
            }
            current[j] = maxOf(diagonal, left, up)
        }
        val swap = previous
        previous = current
        current = swap
    }
    val anchors = ArrayList<Anchor>()
    var i = tokens.size
    var j = vocals.size
    while (i > 0 && j > 0) {
        when (choices[i * width + j].toInt()) {
            1 -> anchors.add(Anchor(--i, --j))
            2 -> i--
            else -> j--
        }
    }
    return anchors.asReversed()
}

private fun timeMap(tokens: List<LyricToken>, vocals: List<VocalWord>, anchors: List<Anchor>): TimeMap? {
    val times = anchors.mapNotNull { anchor ->
        tokens[anchor.token].original?.startMs?.let { it to vocals[anchor.vocal].startMs }
    }
    if (times.size < 6) return null
    val range = times.last().first - times.first().first
    if (range < 4_000L) return null
    val scales = times.take(times.size / 3).flatMap { (firstStart, firstHeard) ->
        times.takeLast(times.size / 3).mapNotNull { (lastStart, lastHeard) ->
            (lastStart - firstStart).takeIf { it >= range / 2 }?.let { (lastHeard - firstHeard).toDouble() / it }
        }
    }.sorted()
    val scale = scales.getOrNull(scales.size / 2)?.takeIf { it in 0.65..1.55 } ?: return null
    val offsets = times.map { (start, heard) -> heard - start * scale }.sorted()
    return TimeMap(scale, offsets[offsets.size / 2])
}

private fun transformTiming(document: LyricsDocument, map: TimeMap, duration: Long): LyricsDocument {
    fun transform(time: Long) = map.apply(time).coerceAtMost(duration)
    return document.copy(lines = document.lines.map { line ->
        line.copy(
            startMs = line.startMs?.let(::transform),
            endMs = line.endMs?.let(::transform),
            words = line.words.map { word -> word.copy(startMs = transform(word.startMs), endMs = transform(word.endMs)) },
        )
    })
}
