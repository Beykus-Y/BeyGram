package com.beykus.beygram.ui.screens.chat

import java.nio.file.attribute.FileTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async

internal data class AlbumThumbnailSource(val accountId: String, val fileId: Int)

/** Only completed ordinary photos use this still-Bitmap mode. Animated/video-frame decoding has no shared key. */
internal data class AlbumThumbnailKey(
    val source: AlbumThumbnailSource,
    val path: String,
    val size: Long,
    val modified: FileTime,
    val dimension: Int,
)

internal class AlbumThumbnailDecodeFlights<K, V>(private val scope: CoroutineScope) {
    private class Entry<V>(val task: Deferred<V>, var readers: Int = 0)
    private val flights = mutableMapOf<K, Entry<V>>()

    suspend fun await(key: K, decode: suspend () -> V): V {
        val entry = synchronized(flights) {
            flights.getOrPut(key) { Entry(scope.async(start = CoroutineStart.LAZY) { decode() }) }
                .also { it.readers++ }
        }
        try {
            return entry.task.await()
        } finally {
            synchronized(flights) {
                if (--entry.readers == 0) {
                    flights.remove(key)
                    entry.task.cancel()
                }
            }
        }
    }
}
