package com.beykus.beygram.domain.lyrics

/** A seekable view of source timing. Explicit ends are exclusive, and overlaps retain their recorded boundaries. */
internal class LyricsTimeline(private val document: LyricsDocument) {
    private val lines = document.lines
    private val lineEnds = LongArray(lines.size)
    private val prefixEnd = LongArray(lines.size)

    init {
        var nextStart = Long.MAX_VALUE
        for (index in lines.indices.reversed()) {
            val line = lines[index]
            lineEnds[index] = line.endMs ?: nextStart
            line.startMs?.let { nextStart = it }
        }
        var furthestEnd = Long.MIN_VALUE
        for (index in lines.indices) {
            furthestEnd = maxOf(furthestEnd, lineEnds[index])
            prefixEnd[index] = furthestEnd
        }
    }

    /** The most recently started line owns focus when vocal intervals overlap. */
    fun activeLineAt(positionMs: Long, latestLine: Int = document.activeLineIndex(positionMs)): Int {
        var index = latestLine
        while (index >= 0 && prefixEnd[index] > positionMs) {
            val line = lines[index]
            if (line.startMs != null && positionMs < lineEnds[index]) return index
            index--
        }
        return -1
    }
}
