package com.beykus.beygram.ui.screens.playback

/** The longest side a decoded cover can have: covers are sampled down by powers of two until a side fits this bound. */
internal const val MAX_DECODED_COVER_SIDE = 1024

/** The weight of the largest regular decoded cover (ARGB_8888, 4 bytes per pixel): 4 MiB. */
internal const val MAX_DECODED_COVER_BYTES: Long = MAX_DECODED_COVER_SIDE.toLong() * MAX_DECODED_COVER_SIDE * 4

/**
 * Covers the player must be able to hand over at once: the current track and both swipe neighbours, which
 * [ArtworkPreloader] warms. A budget below this lets one prefetched cover evict another before the swipe reaches it.
 */
internal const val ARTWORK_PEEK_MIN_ENTRIES = 3

private const val MIB = 1024L * 1024L

/**
 * Byte budget of one peek cache for a process whose heap limit is [maxMemory] (`Runtime.maxMemory()`).
 *
 * A thirty-second of the heap, never less than three of the largest covers (so current, next and previous all fit) and
 * never more than 32 MiB. On a 256 MiB heap that is 12 MiB, on 512 MiB 16 MiB. The peek caches mostly hold the same
 * bitmap objects as the decode cache, so a larger budget keeps covers alive a little longer rather than doubling them.
 */
internal fun artworkPeekBudget(maxMemory: Long): Long =
    (maxMemory / 32).coerceIn(ARTWORK_PEEK_MIN_ENTRIES * MAX_DECODED_COVER_BYTES, 32 * MIB)

/**
 * An LRU bounded by weight that still keeps its [minEntries] most recent entries when they are heavy, up to a hard
 * ceiling of twice [maxBytes]. Memory stays bounded by bytes either way; the floor only stops one large cover from
 * evicting every other one.
 */
internal class WeightedLru<V : Any>(
    val maxBytes: Long,
    private val minEntries: Int,
    private val weigh: (V) -> Long
) {
    private val entries = LinkedHashMap<String, V>(16, 0.75f, true)
    private var total = 0L

    val bytes: Long @Synchronized get() = total
    val size: Int @Synchronized get() = entries.size

    @Synchronized fun get(key: String): V? = entries[key]

    @Synchronized fun put(key: String, value: V) {
        val previous = entries.put(key, value)
        if (previous != null) total -= weigh(previous)
        total += weigh(value)
        trim()
    }

    private fun trim() {
        val iterator = entries.entries.iterator()
        while (iterator.hasNext() && overBudget()) {
            val eldest = iterator.next()
            total -= weigh(eldest.value)
            iterator.remove()
        }
    }

    private fun overBudget(): Boolean =
        total > maxBytes * 2 || (total > maxBytes && entries.size > minEntries)
}
