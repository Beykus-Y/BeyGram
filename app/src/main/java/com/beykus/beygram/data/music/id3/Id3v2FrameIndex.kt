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
 * The index belongs to the exact file version it was built from. It is only reused after [matches] confirms the
 * version, tag size and complete frame-header chain against the same already-open handle that will read the payload.
 */
internal class Id3v2FrameIndex(
    val version: Int,
    val tagSize: Int,
    private val flags: Int,
    private val fileLength: Long,
    private val frames: List<Id3v2FramePosition>,
    private val paddingStart: Long?,
) {
    fun first(id: String): Id3v2FramePosition? = frames.firstOrNull { it.id == id }

    fun all(id: String): List<Id3v2FramePosition> = frames.filter { it.id == id }

    /**
     * Proves that this index still describes [input]. All frame headers are compared, so an atomically replaced file
     * (even one with the same length and mtime) can never reuse offsets that belong to another frame layout.
     */
    fun matches(input: RandomAccessFile): Boolean {
        if (input.length() != fileLength) return false
        input.seek(0L)
        val header = ByteArray(10)
        input.readFully(header)
        if (header[0] != 'I'.code.toByte() ||
            header[1] != 'D'.code.toByte() ||
            header[2] != '3'.code.toByte()
        ) {
            return false
        }
        if ((header[3].toInt() and 0xFF) != version || header[4] != 0.toByte()) return false
        if ((header[5].toInt() and 0xFF) != flags) return false
        if (syncSafe(header, 6) != tagSize.toLong()) return false

        val end = minOf(fileLength, tagSize + 10L)
        val frameHeader = ByteArray(10)
        for (frame in frames) {
            if (frame.offset < 10L || frame.offset + frame.size > end) return false
            input.seek(frame.offset - 10L)
            input.readFully(frameHeader)
            // Compare the known ASCII id byte-for-byte without allocating a String per warm-path frame.
            if (frame.id.indices.any { frameHeader[it].toInt() != frame.id[it].code }) return false
            val size = if (version == 4) syncSafe(frameHeader, 4) else bigEndian(frameHeader, 4)
            if (size != frame.size.toLong() || frameHeader[9] != 0.toByte()) return false
        }
        if (paddingStart != null) {
            // Another same-size, same-mtime file can add frames inside the old tag padding
            // without moving any of the indexed frames. The stop marker is part of the proof.
            input.seek(paddingStart)
            if (input.read() != 0) return false
        }
        return true
    }
}

/**
 * Account scope shared by both ID3 consumers.
 *
 * TDLib audio paths are already account-scoped: the legacy account keeps `filesDir/tdlib/files`, while secondary
 * accounts use `filesDir/tdlib-accounts/<accountId>/files`. The cover reader receives only a path and the lyrics
 * reader receives a [com.beykus.beygram.domain.music.TrackIdentity], so both derive the scope from the same audio
 * file instead of keeping one process-global path key. Files outside that layout are not owned by an account and are
 * scoped by their normalized path.
 */
internal object Id3FileScope {
    fun of(file: File): String {
        val path = file.absoluteFile.normalize().path
        val parts = path.split(File.separatorChar)
        for (i in parts.indices) {
            if (parts[i] == "tdlib-accounts" && i + 2 < parts.size && parts[i + 2] == "files") {
                return "account:${parts[i + 1]}"
            }
            if (parts[i] == "tdlib" && i + 1 < parts.size && parts[i + 1] == "files") {
                return "account:legacy"
            }
        }
        return "path:$path"
    }
}

/**
 * Shared ID3v2 frame index for the embedded-cover and embedded-lyrics readers.
 *
 * The index stores frame ids, offsets and sizes only — never APIC bytes, a decoded Bitmap, USLT text or any other
 * account content. Each caller still opens the file and reads the frame body it needs under its own policy. Entries are
 * keyed by account scope plus file version, and every hit is checked against the caller's open handle before its
 * positions are used. The file's length and mtime are hints only: [Id3v2FrameIndex.matches] is what makes reuse safe
 * when a file is atomically replaced with another version that happens to have the same length and mtime. Tags outside
 * the strict supported shape stay on the legacy readers.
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

    /**
     * Returns an index for [input], which must be the already-open handle of [file]. A cached index is reused only
     * after its complete frame-header chain matches this handle. Any mismatch rebuilds from this same handle.
     */
    @Synchronized
    fun indexFor(input: RandomAccessFile, file: File): Id3v2FrameIndex? {
        val scope = try {
            Id3FileScope.of(file)
        } catch (_: Exception) {
            return null
        }
        val identity = try {
            identity(file, scope)
        } catch (_: Exception) {
            null
        } ?: return null
        var publish = true
        if (entries.containsKey(identity)) {
            val cached = entries[identity]
            // A negative entry means this file version is unsupported; callers keep the legacy reader.
            if (cached == null) return null
            val matches = try {
                cached.matches(input)
            } catch (_: Exception) {
                false
            }
            if (matches) return cached
            // This handle is not the version named by the cache key. Build for the handle, but do not replace the
            // path entry with positions that belong to another inode.
            publish = false
        }

        parseCountForTest += 1
        val index = try {
            build(input)
        } catch (_: Exception) {
            null
        }
        // Publish only while the path still names the version that was keyed. Even if it was replaced between open
        // and build, a later handle is verified by matches() before these positions are used.
        val unchanged = try {
            identity(file, scope) == identity
        } catch (_: Exception) {
            false
        }
        if (publish && unchanged) entries[identity] = index
        return index
    }

    @Synchronized
    internal fun resetForTest() {
        entries.clear()
        parseCountForTest = 0
    }

    @Synchronized
    internal fun sizeForTest(): Int = entries.size

    private fun identity(file: File, scope: String): String? {
        if (!file.isFile) return null
        return "$scope\u0000${file.absolutePath}\u0000${file.length()}\u0000${file.lastModified()}"
    }

    private fun build(input: RandomAccessFile): Id3v2FrameIndex? {
        val length = input.length()
        if (length < 20L) return null
        input.seek(0L)
        val header = ByteArray(10)
        input.readFully(header)
        if (header[0] != 'I'.code.toByte() ||
            header[1] != 'D'.code.toByte() ||
            header[2] != '3'.code.toByte()
        ) {
            return null
        }
        val version = header[3].toInt() and 0xFF
        if (version !in 3..4 || header[4] != 0.toByte()) return null
        val flags = header[5].toInt() and 0xFF
        // Unsynchronisation changes the on-disk byte mapping, v2.3/v2.4 extended headers have different layouts and
        // a v2.4 footer would otherwise look like one more frame header. Those cases keep using the legacy path.
        if ((flags and 0x80) != 0 || (flags and 0x40) != 0 || (flags and 0x10) != 0) return null

        val tagSize = syncSafe(header, 6)
        if (tagSize <= 0L || tagSize > MAX_TAG_BYTES || tagSize + 10L > length) return null
        val end = tagSize + 10L
        val frames = ArrayList<Id3v2FramePosition>(16)
        val frameHeader = ByteArray(10)
        var position = 10L
        var paddingStart: Long? = null
        while (position + 10L <= end) {
            input.seek(position)
            input.readFully(frameHeader)
            if (frameHeader[0] == 0.toByte()) {
                paddingStart = position
                break
            }
            // Compression, encryption, grouping, frame unsync or a length indicator change the
            // framing semantics. Leave those tags on the old consumer-specific handling path.
            if (frameHeader[9] != 0.toByte()) return null
            val id = String(frameHeader, 0, 4, StandardCharsets.US_ASCII)
            if (!id.all { it.isLetterOrDigit() }) return null
            val size = if (version == 4) syncSafe(frameHeader, 4) else bigEndian(frameHeader, 4)
            if (size <= 0L || position + 10L + size > end) return null
            if (frames.size >= MAX_INDEXED_FRAMES) return null
            frames += Id3v2FramePosition(id, position + 10L, size.toInt())
            position += 10L + size
        }
        return Id3v2FrameIndex(version, tagSize.toInt(), flags, length, frames, paddingStart)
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
