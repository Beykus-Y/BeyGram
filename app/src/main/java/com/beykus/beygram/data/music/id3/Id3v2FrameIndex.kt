package com.beykus.beygram.data.music.id3

import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets

/**
 * The position of one ID3v2 frame body inside its file. Only the structural metadata needed to read the body on
 * demand is retained; the payload itself is never part of the index.
 */
internal data class Id3v2FramePosition(
    val id: String,
    /** Absolute file offset of the frame body, after the 10-byte frame header. */
    val offset: Long,
    val size: Int,
)

/**
 * A memory-bounded, metadata-only view of one ID3v2.3/2.4 tag.
 *
 * [version] and [tagSize] describe the exact file version the positions belong to. A different file length or mtime
 * produces a different cache entry, so replacing a tag can never reuse offsets from the previous file.
 */
internal class Id3v2FrameIndex(
    val version: Int,
    val tagSize: Int,
    private val frames: List<Id3v2FramePosition>,
) {
    fun first(id: String): Id3v2FramePosition? = frames.firstOrNull { it.id == id }

    fun all(id: String): List<Id3v2FramePosition> = frames.filter { it.id == id }
}

/**
 * Shared ID3v2 frame index for the embedded-cover and embedded-lyrics readers.
 *
 * The index stores frame ids, offsets and sizes only — never APIC bytes, a decoded Bitmap, USLT text or any other
 * account content. Each caller still opens the file and reads the frame body it needs under its own policy. The key is
 * the same path/length/mtime identity used for artwork, so an edited file is indexed again instead of reusing stale
 * positions. Entries and frames per entry are bounded; tags outside the strict supported shape stay on the legacy
 * readers.
 */
internal object Id3v2FrameIndexCache {
    private const val MAX_ENTRIES = 8
    private const val MAX_INDEXED_FRAMES = 128
    private const val MAX_TAG_BYTES = 32L * 1024 * 1024

    private val entries = object : LinkedHashMap<String, Id3v2FrameIndex?>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, Id3v2FrameIndex?>?,
        ): Boolean = size > MAX_ENTRIES
    }

    @Volatile
    internal var parseCountForTest: Int = 0
        private set

    @Synchronized
    fun indexFor(file: File): Id3v2FrameIndex? {
        val identity = identity(file) ?: return null
        if (entries.containsKey(identity)) return entries[identity]

        parseCountForTest += 1
        val index = try {
            build(file)
        } catch (_: Exception) {
            null
        }
        // Do not publish positions for a file that changed while it was being indexed.
        if (identity(file) != identity) return null
        entries[identity] = index
        return index
    }

    @Synchronized
    internal fun resetForTest() {
        entries.clear()
        parseCountForTest = 0
    }

    @Synchronized
    internal fun sizeForTest(): Int = entries.size

    private fun identity(file: File): String? {
        if (!file.isFile) return null
        return "${file.absolutePath}\u0000${file.length()}\u0000${file.lastModified()}"
    }

    private fun build(file: File): Id3v2FrameIndex? {
        RandomAccessFile(file, "r").use { input ->
            if (input.length() < 20L) return null
            val header = ByteArray(10)
            input.readFully(header)
            if (header[0] != 'I'.code.toByte() ||
                header[1] != 'D'.code.toByte() ||
                header[2] != '3'.code.toByte()
            ) {
                return null
            }
            val version = header[3].toInt() and 0xFF
            if (version !in 3..4) return null
            val flags = header[5].toInt() and 0xFF
            // Unsynchronisation changes the on-disk byte mapping, v2.3/v2.4 extended headers have different layouts and
            // a v2.4 footer would otherwise look like one more frame header. Those cases keep using the legacy path.
            if ((flags and 0x80) != 0 || (flags and 0x40) != 0 || (flags and 0x10) != 0) return null

            val tagSize = syncSafe(header, 6)
            if (tagSize <= 0L || tagSize > MAX_TAG_BYTES) return null
            val end = minOf(input.length(), tagSize + 10L)
            val frames = ArrayList<Id3v2FramePosition>(16)
            val frameHeader = ByteArray(10)
            var position = 10L
            while (position + 10L <= end) {
                input.seek(position)
                input.readFully(frameHeader)
                if (frameHeader[0] == 0.toByte()) break
                val id = String(frameHeader, 0, 4, StandardCharsets.US_ASCII)
                if (!id.all { it.isLetterOrDigit() }) return null
                val size = if (version == 4) syncSafe(frameHeader, 4) else bigEndian(frameHeader, 4)
                if (size <= 0L || position + 10L + size > end) return null
                if (frames.size >= MAX_INDEXED_FRAMES) return null
                frames += Id3v2FramePosition(id, position + 10L, size.toInt())
                position += 10L + size
            }
            return Id3v2FrameIndex(version, tagSize.toInt(), frames)
        }
    }

    private fun syncSafe(data: ByteArray, offset: Int): Long {
        var value = 0L
        for (i in 0 until 4) {
            val part = data[offset + i].toInt() and 0xFF
            if (part >= 128) return -1L
            value = (value shl 7) or part.toLong()
        }
        return value
    }

    private fun bigEndian(data: ByteArray, offset: Int): Long {
        var value = 0L
        for (i in 0 until 4) value = (value shl 8) or (data[offset + i].toInt() and 0xFF).toLong()
        return value
    }
}
