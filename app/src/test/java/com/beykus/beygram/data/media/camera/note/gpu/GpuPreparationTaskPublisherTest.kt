package com.beykus.beygram.data.media.camera.note.gpu

import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class GpuPreparationTaskPublisherTest {
    @Test
    fun workerCannotEnterPreparationBeforeFutureIsPublished() {
        val executor = Executors.newSingleThreadExecutor()
        val monitor = Any()
        var published: Future<Int>? = null
        try {
            val future = GpuPreparationTaskPublisher.submit(
                executor = executor,
                monitor = monitor,
                beforeSubmit = {},
                task = {
                    synchronized(monitor) {
                        checkNotNull(published)
                        1
                    }
                },
                publish = { published = it }
            )

            assertSame(future, published)
            assertEquals(1, future.get(2, TimeUnit.SECONDS))
        } finally {
            executor.shutdownNow()
        }
    }
}
