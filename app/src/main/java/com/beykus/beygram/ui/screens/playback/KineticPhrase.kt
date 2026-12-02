package com.beykus.beygram.ui.screens.playback

import com.beykus.beygram.domain.lyrics.LyricWord
import com.beykus.beygram.domain.lyrics.LyricsDocument
import com.beykus.beygram.domain.lyrics.RichLyricLine
import java.text.Bidi
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * One visual phrase inside the bounded world. It is intentionally independent from the source
 * [RichLyricLine]: a long line becomes several phrases, while a one-word phrase is allowed.
 */
internal data class KineticPhrase(
    val index: Int,
    val lineIndex: Int,
    val text: String,
    val cues: List<KineticCue>,
    val startMs: Long,
    val endMs: Long,
    val estimatedWords: Boolean,
    val phraseInLine: Int,
    val phrasesInLine: Int,
)

/** A whole song of visual phrases. Real word timings always win over estimated ones. */
internal class KineticPhraseTimeline(document: LyricsDocument) {
    val phrases: List<KineticPhrase> = buildPhrases(document)
    private val starts = LongArray(phrases.size) { phrases[it].startMs }

    fun latestStartedPhraseAt(positionMs: Long): Int {
        var low = 0
        var high = phrases.lastIndex
        var found = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (starts[mid] <= positionMs) {
                found = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return found
    }

    fun activePhraseAt(positionMs: Long): Int {
        var found = latestStartedPhraseAt(positionMs)
        while (found >= 0 && phrases[found].endMs <= positionMs) found--
        return found
    }
}

private data class PhraseCues(val cues: List<KineticCue>, val estimated: Boolean)

private fun buildPhrases(document: LyricsDocument): List<KineticPhrase> {
    val out = ArrayList<KineticPhrase>()
    val nextVocalStarts = LongArray(document.lines.size) { -1L }
    var nextStart = -1L
    for (index in document.lines.indices.reversed()) {
        nextVocalStarts[index] = nextStart
        val line = document.lines[index]
        if (line.startMs != null && !line.isInstrumental && line.text.isNotBlank()) {
            nextStart = line.startMs
        }
    }
    document.lines.forEachIndexed { lineIndex, line ->
        val lineStart = line.startMs
        if (lineStart == null || line.isInstrumental || line.text.isBlank()) return@forEachIndexed
        val nextLineStart = nextVocalStarts[lineIndex].takeIf { it > lineStart }
        val phraseCues = phraseCuesFor(line, nextLineStart) ?: return@forEachIndexed
        val groups = groupCues(phraseCues.cues)
        if (groups.isEmpty()) return@forEachIndexed
        val lineEnd = effectiveLineEnd(line, nextLineStart, groups.last().last().endMs ?: lineStart)
        groups.forEachIndexed { phraseInLine, group ->
            val firstCueStart = group.first().startMs ?: lineStart
            val lastCueEnd = group.last().endMs ?: lineEnd
            val start = if (phraseInLine == 0) lineStart else firstCueStart
            val end = if (phraseInLine == groups.lastIndex) {
                max(lastCueEnd, lineEnd)
            } else {
                lastCueEnd
            }
            val text = joinCueText(group, line.text)
            out += KineticPhrase(
                index = out.size,
                lineIndex = lineIndex,
                text = text,
                cues = group,
                startMs = start,
                endMs = max(start + 1L, end),
                estimatedWords = phraseCues.estimated,
                phraseInLine = phraseInLine,
                phrasesInLine = groups.size,
            )
        }
    }
    return out
}

private fun effectiveLineEnd(line: RichLyricLine, nextStart: Long?, fallback: Long): Long {
    val declared = line.endMs ?: nextStart ?: (line.startMs ?: fallback) + 5_000L
    return if (nextStart != null) min(declared, nextStart) else declared
}

private fun phraseCuesFor(line: RichLyricLine, nextStart: Long?): PhraseCues? {
    val real = realCues(line)
    if (real != null) return PhraseCues(real, estimated = false)
    val start = line.startMs ?: return null
    if (line.words.isNotEmpty() && Bidi.requiresBidi(line.text.toCharArray(), 0, line.text.length)) {
        val end = effectiveLineEnd(line, nextStart, start + 4_000L)
        return PhraseCues(listOf(KineticCue(line.text, start, end)), estimated = false)
    }
    val tokens = pseudoTokens(line.text)
    if (tokens.isEmpty()) return null
    val end = effectiveLineEnd(line, nextStart, start + 4_000L)
    return PhraseCues(pseudoCues(tokens, start, end), estimated = true)
}

/** Real word boundaries are used without the old 12-cue cap; unsafe boundaries fall back. */
private fun realCues(line: RichLyricLine): List<KineticCue>? {
    if (line.words.size < 2) return null
    if (Bidi.requiresBidi(line.text.toCharArray(), 0, line.text.length)) return null
    val cues = ArrayList<KineticCue>(line.words.size)
    var cursor = 0
    for (word in line.words) {
        val start = word.startCharIndex
        val end = word.endCharIndexExclusive
        if (start < cursor || end <= start || end > line.text.length) return null
        if (line.text.substring(cursor, start).any { !it.isWhitespace() }) return null
        val joinsWithoutSpace = start > 0 &&
            !line.text[start - 1].isWhitespace() &&
            !line.text[start].isWhitespace()
        if (joinsWithoutSpace && !isCjkBoundary(line.text[start - 1], line.text[start])) return null
        cues += KineticCue(line.text.substring(start, end), word.startMs, word.endMs)
        cursor = end
    }
    if (line.text.substring(cursor).any { !it.isWhitespace() }) return null
    return cues
}

/** Split a line-only source on safe boundaries; never split an Arabic/Indic phrase. */
internal fun pseudoTokens(text: String): List<String> {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return emptyList()
    if (Bidi.requiresBidi(trimmed.toCharArray(), 0, trimmed.length)) return listOf(trimmed)
    val spaceTokens = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (spaceTokens.size >= 2) return spaceTokens
    if (trimmed.any { isCjkOrHangul(it) }) {
        val clusters = graphemeClusters(trimmed)
        return clusters.chunked(2).map { it.joinToString("") }
    }
    return listOf(trimmed)
}

/** Approximate word timing from graphemes, syllables and punctuation. Never used for real cues. */
internal fun pseudoCues(tokens: List<String>, startMs: Long, endMs: Long): List<KineticCue> {
    if (tokens.isEmpty()) return emptyList()
    val span = (endMs - startMs).coerceAtLeast(300L)
    val weights = tokens.map { wordWeight(it) }
    val pauses = tokens.map { punctuationPause(it) }
    val total = weights.sum() + pauses.sum()
    if (total <= 0f) return tokens.mapIndexed { index, token ->
        val at = startMs + span * index / tokens.size
        KineticCue(token, at, at + span / tokens.size)
    }
    var cursor = startMs.toFloat()
    return tokens.mapIndexed { index, token ->
        val wordStart = cursor
        val wordEnd = min(endMs.toFloat(), wordStart + span * weights[index] / total)
        cursor = wordEnd + span * pauses[index] / total
        KineticCue(token, wordStart.toLong(), max(wordStart.toLong() + 1L, wordEnd.toLong()))
    }
}

private fun wordWeight(token: String): Float {
    val text = token.trim()
    if (text.isEmpty()) return 1f
    val codePoints = text.codePointCount(0, text.length)
    val syllables = syllableCount(text)
    val cjk = text.any { isCjkOrHangul(it) }
    return max(1f, codePoints * 0.55f + syllables * (if (cjk) 0.8f else 1.0f))
}

private fun syllableCount(text: String): Int {
    if (text.any { isCjkOrHangul(it) }) return text.count { isCjkOrHangul(it) }.coerceAtLeast(1)
    val groups = Regex("[aeiouyаеёиоуыэюяіїє]+", RegexOption.IGNORE_CASE).findAll(text).count()
    return groups.coerceAtLeast(1)
}

private fun punctuationPause(token: String): Float {
    val last = token.trimEnd().lastOrNull() ?: return 0f
    return when (last) {
        '.', '!', '?', '…' -> 2.2f
        ',', ';', ':', '—', '–' -> 1.1f
        ')' , ']' , '}' -> 0.6f
        else -> 0f
    }
}

private fun groupCues(cues: List<KineticCue>): List<List<KineticCue>> {
    if (cues.isEmpty()) return emptyList()
    val groups = ArrayList<MutableList<KineticCue>>()
    var current = ArrayList<KineticCue>()
    cues.forEachIndexed { index, cue ->
        current += cue
        val next = cues.getOrNull(index + 1)
        val strong = cue.text.trimEnd().lastOrNull() in setOf('.', '!', '?', '…')
        val medium = cue.text.trimEnd().lastOrNull() in setOf(',', ';', ':', '—', '–')
        val gap = next?.startMs?.let { it - (cue.endMs ?: it) } ?: 0L
        val duration = (cue.endMs ?: cue.startMs ?: 0L) - (current.first().startMs ?: 0L)
        val breakNow = current.size >= 5 ||
            (current.size >= 2 && strong) ||
            (current.size >= 2 && medium) ||
            (current.size >= 2 && gap > 420L) ||
            (current.size >= 2 && duration > 3_200L) ||
            next == null
        if (breakNow) {
            groups += current
            current = ArrayList()
        }
    }
    if (current.isNotEmpty()) groups += current
    // Avoid a lonely final word after a full five-word group: rebalance to 4 + 2.
    if (groups.size > 1 && groups.last().size == 1 && groups[groups.lastIndex - 1].size > 2) {
        val moved = groups[groups.lastIndex - 1].removeAt(groups[groups.lastIndex - 1].lastIndex)
        groups.last().add(0, moved)
    }
    return groups
}

private fun joinCueText(cues: List<KineticCue>, source: String): String =
    if (source.any { isCjkOrHangul(it) } && !source.contains(' ')) {
        cues.joinToString("") { it.text }
    } else {
        cues.joinToString(" ") { it.text }
    }

private fun graphemeClusters(text: String): List<String> {
    val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
    iterator.setText(text)
    val out = ArrayList<String>()
    var start = iterator.first()
    var end = iterator.next()
    while (end != BreakIterator.DONE) {
        out += text.substring(start, end)
        start = end
        end = iterator.next()
    }
    return out
}

private fun isCjkBoundary(left: Char, right: Char): Boolean = isCjkOrHangul(left) && isCjkOrHangul(right)

private fun isCjkOrHangul(char: Char): Boolean {
    val code = char.code
    return code in 0x3040..0x30FF ||
        code in 0x3400..0x4DBF ||
        code in 0x4E00..0x9FFF ||
        code in 0xAC00..0xD7AF ||
        code in 0xF900..0xFAFF
}