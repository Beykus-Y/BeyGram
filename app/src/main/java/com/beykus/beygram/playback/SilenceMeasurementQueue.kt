package com.beykus.beygram.playback

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

/**
 * One requested silence measurement. [key] names the file and [fileLength] names the complete version, so repeated
 * requests for one version coalesce while a replaced file is a different request.
 */
internal interface SilenceMeasurementTask {
    val key: String
    val fileLength: Long
    suspend fun measure()
}

/**
 * Runs silence measurements one at a time on [scope]. Submitting a task that is already running or queued for the same
 * [SilenceMeasurementTask.key] and [SilenceMeasurementTask.fileLength] adds no work. A newer length of one key replaces
 * its queued older version. A failed measurement is dropped and never cached, so the next request retries it.
 *
 * The worker belongs to [scope], not to the caller that submitted the task: cancelling one requester cannot cancel a
 * measurement that another request may still need.
 */
internal class SilenceMeasurementQueue(private val scope: CoroutineScope) {
    private val lock = Any()
    private val queued = LinkedHashSet<SilenceMeasurementTask>()
    private var running = false

    fun submit(tasks: Collection<SilenceMeasurementTask>) {
        if (tasks.isEmpty()) return
        val start = synchronized(lock) {
            for (task in tasks) {
                if (queued.any { it.key == task.key && it.fileLength == task.fileLength }) continue
                queued.removeAll { it.key == task.key }
                queued.add(task)
            }
            if (running || queued.isEmpty()) {
                false
            } else {
                running = true
                true
            }
        }
        if (start) scope.launch { drain() }
    }

    private suspend fun drain() {
        while (true) {
            val task = synchronized(lock) {
                queued.firstOrNull() ?: run {
                    running = false
                    null
                }
            } ?: return
            try {
                task.measure()
            } catch (cancelled: CancellationException) {
                synchronized(lock) {
                    queued.clear()
                    running = false
                }
                throw cancelled
            } catch (_: Exception) {
                // A transient failure is not stored: removing the task below lets the next request retry it.
            } finally {
                // Do not release ownership here: the loop still has to re-check the queue. Clearing [running] before
                // that check would let a submission start a second worker while this one continues with the next task.
                synchronized(lock) { queued.remove(task) }
            }
            // Claims submitted between two files join this worker instead of launching another one.
            yield()
        }
    }
}
