package com.beykus.beygram.data.yandex

/**
 * One listening event for the history endpoint. The endpoint and its fields are not yet checked against the live API
 * (see docs/yandex-listening-history.md), so nothing sends these events in this change.
 */
internal data class YandexPlayEvent(
    val trackId: String,
    val albumId: String?,
    val startedAtMs: Long,
    val playedSeconds: Double,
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
