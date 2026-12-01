package com.beykus.beygram.ui.screens.playback

import com.beykus.beygram.domain.lyrics.LyricsDocument
import java.text.Normalizer
import java.util.Locale

internal enum class KineticSection { Verse, Refrain }

/**
 * Styling hint for each lyric line. A refrain is only a repeated block inside one uninterrupted vocal
 * run, never a single repeated line and never a block that crosses an instrumental gap. The map is a
 * local heuristic with a confidence value, not verified song metadata.
 */
internal data class KineticSectionMap(
    val sections: List<KineticSection>,
    val confidence: Float,
) {
    val hasRefrain: Boolean get() = sections.any { it == KineticSection.Refrain }

    fun sectionAt(index: Int): KineticSection =
        sections.getOrNull(index) ?: KineticSection.Verse

    companion object {
        val Empty = KineticSectionMap(emptyList(), 0f)
    }
}

internal object KineticSectionDetector {
    private const val MAX_LINES = 512
    private const val MIN_BLOCK = 2
    private const val MAX_BLOCK = 4
    private const val MIN_CONFIDENCE = 0.20f

    fun analyze(document: LyricsDocument): KineticSectionMap {
        val lines = document.lines
        if (lines.size < MIN_BLOCK * 2 || lines.size > MAX_LINES) return KineticSectionMap.Empty
        val normalized = lines.map { line ->
            if (line.isInstrumental || line.text.isBlank()) null else normalize(line.text)
        }
        val vocalCount = normalized.count { it != null }
        if (vocalCount < MIN_BLOCK * 2) return KineticSectionMap.Empty

        val candidates = ArrayList<Candidate>()
        var runStart = 0
        while (runStart < normalized.size) {
            if (normalized[runStart] == null) {
                runStart++
                continue
            }
            var runEnd = runStart
            while (runEnd < normalized.size && normalized[runEnd] != null) runEnd++
            for (start in runStart until runEnd) {
                for (size in MIN_BLOCK..MAX_BLOCK) {
                    if (start + size > runEnd) break
                    val key = buildKey(normalized, start, size) ?: continue
                    candidates += Candidate(start, size, key)
                }
            }
            runStart = runEnd
        }
        if (candidates.isEmpty()) return KineticSectionMap.Empty

        val groups = candidates.groupBy { it.key }
            .mapNotNull { (_, occurrences) ->
                if (occurrences.size < 2) return@mapNotNull null
                val size = occurrences.first().size
                Block(
                    start = occurrences.minOf { it.start },
                    size = size,
                    count = occurrences.size,
                    starts = occurrences.map { it.start }.sorted(),
                )
            }
            .sortedWith(
                compareByDescending<Block> { it.size * (it.count - 1) }
                    .thenByDescending { it.size }
                    .thenBy { it.start }
            )
        if (groups.isEmpty()) return KineticSectionMap.Empty

        val marked = BooleanArray(lines.size)
        for (block in groups) {
            val ranges = block.starts.map { start -> start until start + block.size }
            if (ranges.any { range -> range.any { marked[it] } }) continue
            for (range in ranges) {
                for (index in range) marked[index] = true
            }
        }
        val markedCount = marked.count { it }
        val confidence = markedCount.toFloat() / vocalCount
        if (confidence < MIN_CONFIDENCE) return KineticSectionMap.Empty
        return KineticSectionMap(
            sections = lines.indices.map { if (marked[it]) KineticSection.Refrain else KineticSection.Verse },
            confidence = confidence,
        )
    }

    private fun buildKey(lines: List<String?>, start: Int, size: Int): String? {
        val builder = StringBuilder(size * 24)
        for (index in start until start + size) {
            val line = lines[index] ?: return null
            if (line.length < 2) return null
            builder.append(line).append('\u0001')
        }
        return builder.toString()
    }

    private fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .filter { it.isLetterOrDigit() }

    private data class Candidate(val start: Int, val size: Int, val key: String)

    private data class Block(
        val start: Int,
        val size: Int,
        val count: Int,
        val starts: List<Int>,
    )
}
