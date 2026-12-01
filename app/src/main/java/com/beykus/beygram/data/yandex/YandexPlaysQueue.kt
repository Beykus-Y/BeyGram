package com.beykus.beygram.data.yandex

/**
 * One listening event for the `/plays` endpoint. The fields follow the cross-checked contract (#1287 comment 7309295938,
 * §7.2); the endpoint itself is not sent to yet, so nothing in this change reaches the service. Seconds are doubles,
 * times are epoch milliseconds, and [changeReason] is null for a pause report.
 */
internal data class YandexPlayEvent(
    val trackId: String,
    val albumId: String?,
    val startedAtMs: Long,
    val playedSeconds: Double,
    val playId: String = "",
    val from: String = "",
    val context: String = "other",
    val contextItem: String? = null,
    val endPositionSeconds: Double = playedSeconds,
    val trackLengthSeconds: Double = 0.0,
    val startPositionSeconds: Double = 0.0,
    val seek: Boolean = false,
    val pause: Boolean = false,
    val isRepeated: Boolean = false,
    val changeReason: String? = null,
    val radioSessionId: String? = null,
    val batchId: String? = null,
)

/**
 * Bounded, de-duplicated queue of listening events waiting to be sent. At most [capacity] events are kept: the oldest
 * is dropped first. While an event is queued, the same track with the same start time is ignored, so a retry of the
 * same listen is not queued twice. Once taken, an event is no longer tracked.
 */
internal class YandexPlaysQueue(private val capacity: Int = MAX_QUEUED) {
    private val events = ArrayDeque<YandexPlayEvent>()
    private val keys = HashSet<String>()

    /** Queues [event]. False when it is already queued. */
    @Synchronized
    fun offer(event: YandexPlayEvent): Boolean {
        if (!keys.add(keyOf(event))) return false
        events.addLast(event)
        while (events.size > capacity) {
            keys.remove(keyOf(events.removeFirst()))
        }
        return true
    }

    /** Removes and returns up to [max] of the oldest events. */
    @Synchronized
    fun take(max: Int): List<YandexPlayEvent> {
        val taken = ArrayList<YandexPlayEvent>()
        while (taken.size < max && events.isNotEmpty()) {
            val event = events.removeFirst()
            keys.remove(keyOf(event))
            taken += event
        }
        return taken
    }

    @Synchronized
    fun size(): Int = events.size

    companion object {
        const val MAX_QUEUED = 200

        private fun keyOf(event: YandexPlayEvent): String = "${event.trackId}|${event.startedAtMs}"
    }
}
