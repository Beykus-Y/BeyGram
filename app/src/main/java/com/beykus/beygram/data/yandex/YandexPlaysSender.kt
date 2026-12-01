package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.update.UpdateChannel
import com.beykus.beygram.data.update.updateChannelFor

/**
 * Master switch for sending `/plays`. Off until the request identity is checked against the live service: the contract
 * (#1287 comment 7309295938, §7.3 and §9) conflicts on the client and device headers, so nothing is sent by default.
 */
internal const val YANDEX_PLAYS_SEND_ENABLED = false

/** True only in the DEV channel and only once [YANDEX_PLAYS_SEND_ENABLED] is switched on. */
internal fun yandexPlaysSendAllowed(packageName: String): Boolean =
    YANDEX_PLAYS_SEND_ENABLED && updateChannelFor(packageName) == UpdateChannel.DevBeta

/**
 * Drains [queue] to the service in batches of up to [BATCH_SIZE]. A batch that fails is queued again and the pass
 * stops, so a failing service is not hammered in a loop. A batch is dropped instead of re-queued when the failure
 * cannot be fixed by retrying (a rejected request, a changed answer, a missing resource), or after [MAX_ATTEMPTS]
 * failed passes. Events the server cannot take are dropped, not retried. Re-queued events go to the back of the queue,
 * so their order relative to newer events can change.
 */
internal class YandexPlaysSender(
    private val queue: YandexPlaysQueue,
    private val send: (List<YandexPlayEvent>) -> ProviderResult<Unit>,
) {
    private val failedPasses = HashMap<String, Int>()

    /** Sends queued events until the queue is empty or a batch fails. Returns how many events were confirmed. */
    fun drain(): Int {
        var confirmed = 0
        while (true) {
            val taken = queue.take(BATCH_SIZE)
            if (taken.isEmpty()) return confirmed
            val batch = taken.filter(::isSendable)
            if (batch.isEmpty()) continue
            val batchKey = YandexPlaysQueue.keyOf(batch.first())
            when (val result = send(batch)) {
                is ProviderResult.Success -> {
                    confirmed += batch.size
                    failedPasses.remove(batchKey)
                }
                is ProviderResult.Failure -> {
                    val attempts = (failedPasses[batchKey] ?: 0) + 1
                    if (result.failure in PERMANENT_FAILURES || attempts >= MAX_ATTEMPTS) {
                        failedPasses.remove(batchKey)
                    } else {
                        failedPasses[batchKey] = attempts
                        batch.forEach { queue.offer(it) }
                    }
                    return confirmed
                }
            }
        }
    }

    companion object {
        /** The most events one `/plays` request carries. */
        const val BATCH_SIZE = 5

        /** Failed passes after which a batch is dropped even when the failure looked retryable. */
        const val MAX_ATTEMPTS = 3

        /** Failures a retry cannot fix: the request was rejected, or the answer no longer has the expected shape. */
        val PERMANENT_FAILURES = setOf(
            MusicProviderFailure.ServiceChanged,
            MusicProviderFailure.Unknown,
            MusicProviderFailure.NotFound,
        )
    }
}
