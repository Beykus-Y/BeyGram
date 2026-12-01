package com.beykus.beygram.data.lyrics

import com.beykus.beygram.domain.lyrics.LrcParser
import com.beykus.beygram.domain.lyrics.LyricWord
import com.beykus.beygram.domain.lyrics.LyricsSyncMode
import com.beykus.beygram.domain.lyrics.RichLyricLine
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

/** Reads plaintext timed lyrics in local metadata. YRC uses absolute segments, KRC line-relative ones. */
internal object KaraokeTagParser {
    private val header = Regex("""^\[(-?\d{1,9}),(-?\d{1,9})]""")
    private val yrc = Regex("""\((-?\d{1,9}),(-?\d{1,9}),\d{1,6}\)""")
    private val krc = Regex("""<(-?\d{1,9}),(-?\d{1,9}),\d{1,6}>""")
    private val krcOffset = Regex("""^\[offset:\s*([+-]?\d{1,7})]$""", RegexOption.IGNORE_CASE)

    fun parse(raw: String): Pair<LyricsSyncMode, List<RichLyricLine>>? {
        if (raw.length > LrcParser.MAX_INPUT_CHARS) return null
        val rows = raw.removePrefix("\uFEFF").lineSequence().map { it.trimStart() }.toList()
        val relative = rows.any { row ->
            header.find(row)?.let { krc.find(row, it.range.last + 1)?.range?.first == it.range.last + 1 } == true
        }
        val segmentMarker = if (relative) krc else yrc
        var sawSegmentMarker = false
        val offsetMs = if (relative) rows.firstNotNullOfOrNull {
            krcOffset.matchEntire(it.trimEnd())?.groupValues?.get(1)?.toLongOrNull()
        } ?: 0L else 0L
        val parsed = ArrayList<RichLyricLine>()
        for (row in rows) {
            val clock = header.find(row) ?: continue
            val start = clock.groupValues[1].toLong()
            val duration = clock.groupValues[2].toLong()
            val startMs = start + offsetMs
            val endMs = startMs + duration
            if (start < 0L || startMs < 0L || duration < 0L || endMs > MAX_TIMESTAMP_MS) continue
            val content = row.substring(clock.range.last + 1)
            val markers = segmentMarker.findAll(content).take(MAX_SEGMENTS_PER_LINE + 1).toList()
            if (markers.isNotEmpty()) sawSegmentMarker = true
            if (markers.size > MAX_SEGMENTS_PER_LINE) continue
            parsed += parseLine(content, markers, startMs, endMs, if (relative) startMs else 0L)
            if (parsed.size > MAX_LINES) return null
        }

        // A numeric bracket alone is not enough to distinguish these private formats from plain text.
        if (!sawSegmentMarker || parsed.none { it.text.isNotBlank() }) return null
        val lines = if (relative) withKrcLanguageLayers(rows, parsed) else parsed
        val mode = if (lines.any { it.words.isNotEmpty() }) LyricsSyncMode.WordSynced else LyricsSyncMode.LineSynced
        return mode to lines.sortedBy { it.startMs }
    }

    private fun parseLine(
        content: String,
        markers: List<MatchResult>,
        lineStart: Long,
        lineEnd: Long,
        segmentBase: Long,
    ): RichLyricLine {
        val text = StringBuilder(content.length)
        val ranges = ArrayList<IntRange>(markers.size)
        val prefixEnd = markers.firstOrNull()?.range?.first ?: content.length
        text.append(content, 0, prefixEnd)
        for ((index, marker) in markers.withIndex()) {
            val from = text.length
            val end = markers.getOrNull(index + 1)?.range?.first ?: content.length
            text.append(content, marker.range.last + 1, end)
            ranges += from until text.length
        }
        val lineText = text.toString()
        val words = ArrayList<LyricWord>(markers.size)
        var previousStart = lineStart
        for ((index, marker) in markers.withIndex()) {
            val range = ranges[index]
            if (range.isEmpty() || lineText.substring(range.first, range.last + 1).isBlank()) continue
            val sourceStart = marker.groupValues[1].toLong()
            val start = sourceStart + segmentBase
            val end = start + marker.groupValues[2].toLong()
            if (sourceStart < 0L || start !in previousStart..lineEnd || end <= start || end > lineEnd) {
                words.clear()
                break
            }
            val word = LyricWord.validated(lineText, start, end, range.first, range.last + 1)
            if (word == null) {
                words.clear()
                break
            }
            words += word
            previousStart = start
        }
        return RichLyricLine(lineStart, lineEnd, lineText, isInstrumental = lineText.isBlank(), words = words)
    }

    private fun withKrcLanguageLayers(rows: List<String>, lines: List<RichLyricLine>): List<RichLyricLine> {
        val header = rows.firstOrNull { it.startsWith("[language:") && it.endsWith(']') } ?: return lines
        val encoded = header.substring("[language:".length, header.lastIndex)
        if (encoded.length > MAX_LANGUAGE_CHARS) return lines
        val raw = try {
            String(Base64.getDecoder().decode(encoded.trim()), Charsets.UTF_8)
        } catch (_: IllegalArgumentException) {
            return lines
        }
        if (!hasBoundedJsonDepth(raw)) return lines
        val layers = runCatching { JSONObject(raw).optJSONArray("content") }.getOrNull() ?: return lines
        var translations: JSONArray? = null
        var romanizations: JSONArray? = null
        val vocalCount = lines.count { it.text.isNotBlank() }
        for (i in 0 until layers.length()) {
            val layer = layers.optJSONObject(i) ?: continue
            val content = layer.optJSONArray("lyricContent") ?: continue
            when (layer.optInt("type", -1)) {
                1 -> translations = content.takeIf { it.length() == lines.size }
                0 -> romanizations = content.takeIf { it.length() == vocalCount }
            }
        }
        var vocalIndex = 0
        return lines.mapIndexed { index, line ->
            line.copy(
                translation = layerText(translations, index, " "),
                romanization = if (line.text.isNotBlank()) layerText(romanizations, vocalIndex++, "") else null,
            )
        }
    }

    private fun layerText(layer: JSONArray?, index: Int, separator: String): String? {
        val row = layer?.optJSONArray(index) ?: return null
        return (0 until row.length()).mapNotNull { row.opt(it) as? String }
            .joinToString(separator).takeIf { it.isNotBlank() }
    }

    private fun hasBoundedJsonDepth(text: String): Boolean {
        var depth = 0
        var quoted = false
        var escaped = false
        for (char in text) {
            if (quoted) {
                if (escaped) escaped = false
                else if (char == '\\') escaped = true
                else if (char == '"') quoted = false
            } else {
                when (char) {
                    '"' -> quoted = true
                    '/', '#', '\'' -> return false
                    '{', '[' -> if (++depth > 12) return false
                    '}', ']' -> if (--depth < 0) return false
                }
            }
        }
        return !quoted && depth == 0
    }

    private const val MAX_TIMESTAMP_MS = 24 * 60 * 60_000L
    private const val MAX_LINES = 2_048
    private const val MAX_SEGMENTS_PER_LINE = 512
    private const val MAX_LANGUAGE_CHARS = 64 * 1024
}
