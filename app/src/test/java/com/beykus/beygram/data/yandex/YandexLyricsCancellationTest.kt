package com.beykus.beygram.data.yandex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.concurrent.CancellationException

class YandexLyricsCancellationTest {
    @Test fun cancellationRunsCurrentActionOnce() {
        val token = YandexLyricsCancellation()
        var calls = 0
        token.register { calls++ }
        token.cancel()
        token.cancel()
        assertEquals(1, calls)
        assertThrows(CancellationException::class.java) { token.throwIfCancelled() }
    }

    @Test fun registrationAfterCancellationCancelsImmediately() {
        val token = YandexLyricsCancellation()
        token.cancel()
        var calls = 0
        token.register { calls++ }
        assertEquals(1, calls)
    }

    @Test fun disposedOperationIsNotCancelled() {
        val token = YandexLyricsCancellation()
        var calls = 0
        token.register { calls++ }.close()
        token.cancel()
        assertEquals(0, calls)
    }
}
