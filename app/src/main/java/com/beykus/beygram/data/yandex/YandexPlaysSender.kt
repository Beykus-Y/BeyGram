package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.ProviderResult

/**
 * Drains [queue] to the service in batches of up to [BATCH_SIZE]. A batch the service does not confirm is queued again
 * and the pass stops, so a failing service is not hammered in a loop. Events the server cannot take are dropped, not
 * retried. Re-queued events go to the back of the queue, so their order relative to newer events can change.
 *
 * Nothing starts this sender yet: there is no event source and no DEV gate, so this change sends nothing.
 */
internal class YandexPlaysSender(
    private val queue: YandexPlaysQueue,
    private val send: (List<YandexPlayEvent>) -> ProviderResult<Unit>,
) {
    /** Sends queued events until the queue is empty or a batch fails. Returns how many events were confirmed. */
    fun drain(): Int {
        var confirmed = 0
        while (true) {
            val taken = queue.take(BATCH_SIZE)
            if (taken.isEmpty()) return confirmed
            val batch = taken.filter(::isSendable)
            if (batch.isEmpty()) continue
            when (send(batch)) {
                is ProviderResult.Success -> confirmed += batch.size
                is ProviderResult.Failure -> {
                    batch.forEach { queue.offer(it) }
                    return confirmed
                }
            }
        }
    }

    companion object {
        /** The most events one `/plays` request carries. */
        const val BATCH_SIZE = 5
    }
}
