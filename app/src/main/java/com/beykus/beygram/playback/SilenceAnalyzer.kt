package com.beykus.beygram.playback

import android.content.Context
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * Measures silence at the start and end of downloaded music in the background. Files are measured one at a time,
 * and not while the battery saver is on. Measuring uses no network, because the file is already downloaded. Secret, view-once and streamed media are never measured.
 * Every complete version of a file is measured once and then answered from [SilenceEdgeStore].
 */
internal object SilenceAnalyzer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** One measurement at a time, so requests from quick track changes never decode in parallel. */
    private val queue = SilenceMeasurementQueue(scope)

    /**
     * Measures the items that are complete public music files and have no stored result yet. Every disk check,
     * including the file size that names the version, runs on the analyzer's background scope: this may be called
     * from playback on the main thread.
     */
    fun request(context: Context, items: List<PlaybackItem>) {
        val app = context.applicationContext
        val measurable = items.filter { isMeasurable(it) }
        if (measurable.isEmpty()) return
        scope.launch {
            val tasks = measurable.mapNotNull { item ->
                // Admission runs on the background scope, so it is the one place that may re-stat a replaced version.
                // Only a complete file has a stable version: a partial download has fewer bytes than the message says.
                val length = completeFileLength(item, refreshReplaced = true) ?: return@mapNotNull null
                val key = cacheKey(item)
                // Once the store is warm, a stored version needs neither a task nor a worker.
                if (SilenceEdgeStore.lookup(key, length) != null) return@mapNotNull null
                MeasurementTask(app, item.path, key, length)
            }
            queue.submit(tasks)
        }
    }

    /** One queued version of one complete file. The file is checked again right before decoding. */
    private class MeasurementTask(
        private val app: Context,
        private val path: String,
        override val key: String,
        override val fileLength: Long
    ) : SilenceMeasurementTask {
        override suspend fun measure() {
            SilenceEdgeStore.warm(app)
            if (SilenceEdgeStore.lookup(key, fileLength) != null) return
            // A closed gate only postpones the work: the next queue change asks again.
            if (!allowedInBackground(app)) return
            val file = File(path)
            // The file was replaced or removed after it was queued; a new request carries the new version.
            if (!file.isFile || file.length() != fileLength) return
            // A null result is a failed or timed-out decode. It is not stored, so a later request tries again.
            val edges = SilenceEdgeDecoder.analyze(path) ?: return
            SilenceEdgeStore.put(app, key, edges, fileLength, System.currentTimeMillis())
        }
    }

    /**
     * Only complete music with a stable identity: a Telegram file id, or a provider row key whose copy is written whole.
     * Secret and view-once media are excluded.
     */
    internal fun isMeasurable(item: PlaybackItem): Boolean =
        item.isMusic &&
            !item.systemPrivate &&
            item.growing == null &&
            item.path.isNotBlank() &&
            (item.fileId != null || LazyTrackRegistry.isLazyKey(item.key))

    internal fun cacheKey(item: PlaybackItem): String =
        if (item.fileId == null) item.key else "${item.accountId}:${item.fileId}"

    /**
     * The stored measurement of a complete file. Null when the item is not measurable, the file is partial or changed,
     * or it has not been measured yet. Reads only memory and one file length, so it is cheap enough for playback.
     */
    fun cachedEdges(item: PlaybackItem): SilenceEdges? {
        if (!isMeasurable(item)) return null
        val length = completeFileLength(item) ?: return null
        return SilenceEdgeStore.lookup(cacheKey(item), length)
    }

    /** Complete versions of files by path. A finished version never changes, so a matching entry needs no disk read. */
    private val completeLengths = CompleteFileLengths()

    /**
     * The length of a complete file version, or null while it is partial or missing. A Telegram file is complete when
     * its size matches the message. A provider copy is downloaded under its final name only after the last byte, so
     * any non-empty copy is complete.
     *
     * [refreshReplaced] is true only on the analyzer's background admission path. Playback keeps using the remembered
     * version and never adds a disk read there.
     */
    private fun completeFileLength(item: PlaybackItem, refreshReplaced: Boolean = false): Long? =
        if (item.fileId == null) {
            File(item.path).length().takeIf { it > 0L }
        } else {
            completeLengths.lengthFor(item.path, item.sizeBytes, refreshReplaced)
        }

    /**
     * Measuring decodes a few seconds of a file that is already on the device and uses no network, so it only yields
     * to the battery saver. A signal that cannot be read counts as allowed.
     */
    internal fun allowedInBackground(context: Context): Boolean =
        !runCatching { context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true }.getOrDefault(false)
}

/**
 * Remembers which complete version a path holds. A matching remembered length needs no disk read. A different length
 * means the same path was replaced, so only the background admission path passes [refreshReplaced] true to ask the disk
 * once; playback asks with false and keeps the old version instead of adding a read on its own thread.
 */
internal class CompleteFileLengths(
    private val lengthOf: (String) -> Long = { File(it).length() }
) {
    private val lengths = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun lengthFor(path: String, sizeBytes: Long, refreshReplaced: Boolean): Long? {
        if (sizeBytes <= 0L) return null
        val known = lengths[path]
        if (known == sizeBytes) return known
        // A different remembered length belongs to a replaced file. Only admission re-checks it.
        if (known != null && !refreshReplaced) return null
        val length = lengthOf(path)
        if (length != sizeBytes) return null
        if (lengths.size >= MAX_CACHED_LENGTHS) lengths.clear()
        lengths[path] = length
        return length
    }

    private companion object {
        const val MAX_CACHED_LENGTHS = 512
    }
}
