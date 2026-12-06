package com.beykus.beygram.data.media.camera.note.gpu

import java.util.concurrent.ExecutorService
import java.util.concurrent.Future

/**
 * Queues a preparation task and publishes its handle under the monitor the task must acquire
 * before starting. This makes task-start state and cancellation handles observe one ordering.
 */
internal object GpuPreparationTaskPublisher {
    fun <T> submit(
        executor: ExecutorService,
        monitor: Any,
        beforeSubmit: () -> Unit,
        task: () -> T,
        publish: (Future<T>) -> Unit
    ): Future<T> = synchronized(monitor) {
        beforeSubmit()
        executor.submit<T> { task() }.also(publish)
    }
}
