package com.beykus.beygram.data.lyrics

import com.beykus.beygram.domain.lyrics.LrcParser
import com.beykus.beygram.domain.lyrics.LyricWord
import com.beykus.beygram.domain.lyrics.RichLyricLine
import org.yaml.snakeyaml.DumperOptions
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor
import org.yaml.snakeyaml.error.YAMLException
import org.yaml.snakeyaml.representer.Representer

/** Reads the timed subset of Lyricsfile 1.0 returned by LRCLIB's documented v1 API. */
internal object LrclibLyricsfileParser {
    data class TimedLyrics(
        val title: String,
        val artist: String,
        val album: String?,
        val durationMs: Long?,
        val lines: List<RichLyricLine>,
    )

    fun parse(raw: String, recordingDurationMs: Long): TimedLyrics? {
        if (raw.isBlank() || raw.length > LrcParser.MAX_INPUT_CHARS) return null
        val limits = LoaderOptions().apply {
            isAllowDuplicateKeys = false
            maxAliasesForCollections = 0
            nestingDepthLimit = 12
            codePointLimit = LrcParser.MAX_INPUT_CHARS
        }
        val dumper = DumperOptions()
        val root = try {
            Yaml(SafeConstructor(limits), Representer(dumper), dumper, limits).load<Any?>(raw)
        } catch (_: YAMLException) {
            return null
        } as? Map<*, *> ?: return null

        if (root["version"] != "1.0") return null
        val metadata = root["metadata"] as? Map<*, *> ?: return null
        val title = metadata["title"] as? String ?: return null
        val artist = metadata["artist"] as? String ?: return null
        if (metadata["instrumental"] == true) return null
        // The draft does not define the meaning or sign of a global offset.
        if (metadata["offset_ms"] != null && millis(metadata["offset_ms"]) != 0L) return null
        val duration = millis(metadata["duration_ms"])
        if (metadata["duration_ms"] != null && duration == null) return null
        val lastAllowedMs = if (recordingDurationMs in 1..MAX_TIMESTAMP_MS) {
            minOf(MAX_TIMESTAMP_MS, recordingDurationMs + 2_000L)
        } else {
            MAX_TIMESTAMP_MS
        }
        val rows = root["lines"] as? List<*> ?: return null
        if (rows.size > MAX_LINES) return null
        val lines = rows.map { parseLine(it, lastAllowedMs) ?: return null }.sortedBy { it.startMs }
        if (lines.isEmpty()) return null
        return TimedLyrics(title, artist, metadata["album"] as? String, duration, lines)
    }

    private fun parseLine(value: Any?, lastAllowedMs: Long): RichLyricLine? {
        val row = value as? Map<*, *> ?: return null
        val text = row["text"] as? String ?: return null
        val start = millis(row["start_ms"])?.takeIf { it <= lastAllowedMs } ?: return null
        val end = millis(row["end_ms"])?.takeIf { it in start..lastAllowedMs }
        if (row["end_ms"] != null && end == null) return null
        val words = parseWords(row["words"], text, start, end, lastAllowedMs)
        return RichLyricLine(start, end, text, isInstrumental = text.isBlank(), words = words)
    }

    /**
     * The draft format makes word ends optional, and the public catalog usually publishes only `start_ms`.
     * A start stays exact source evidence, while the end is the next source cue (or the explicit line end):
     * the same display boundary the enhanced-LRC parser uses. No start is ever synthesized.
     */
    private fun parseWords(
        value: Any?,
        text: String,
        lineStart: Long,
        lineEnd: Long?,
        lastAllowedMs: Long,
    ): List<LyricWord> {
        val rows = value as? List<*> ?: return emptyList()
        if (rows.size > MAX_WORDS_PER_LINE) return emptyList()
        val limit = lineEnd ?: lastAllowedMs
        val segments = ArrayList<WordSegment>(rows.size)
        var offset = 0
        var previousStart = lineStart
        for (value in rows) {
            val row = value as? Map<*, *> ?: return emptyList()
            val segment = row["text"] as? String ?: return emptyList()
            if (segment.isEmpty() || !text.startsWith(segment, offset)) return emptyList()
            val nextOffset = offset + segment.length
            if (segment.isNotBlank()) {
                val start = millis(row["start_ms"])?.takeIf { it in previousStart..limit } ?: return emptyList()
                val explicitEnd = if (row["end_ms"] != null) {
                    millis(row["end_ms"])?.takeIf { it > start && it <= limit } ?: return emptyList()
                } else {
                    null
                }
                segments += WordSegment(start, explicitEnd, offset, nextOffset)
                previousStart = start
            }
            offset = nextOffset
        }
        if (offset != text.length) return emptyList()
        val words = ArrayList<LyricWord>(segments.size)
        for ((index, segment) in segments.withIndex()) {
            val end = segment.explicitEnd
                ?: segments.getOrNull(index + 1)?.start
                ?: lineEnd
                ?: segment.start
            LyricWord.validated(
                lineText = text,
                startMs = segment.start,
                endMs = end,
                startCharIndex = segment.startCharIndex,
                endCharIndexExclusive = segment.endCharIndex,
            )?.let(words::add)
        }
        return words
    }

    private data class WordSegment(
        val start: Long,
        val explicitEnd: Long?,
        val startCharIndex: Int,
        val endCharIndex: Int,
    )

    private fun millis(value: Any?): Long? = when (value) {
        is Int -> value.toLong()
        is Long -> value
        else -> null
    }?.takeIf { it in 0..MAX_TIMESTAMP_MS }

    private const val MAX_TIMESTAMP_MS = 24 * 60 * 60_000L
    private const val MAX_LINES = 2_048
    private const val MAX_WORDS_PER_LINE = 512
}