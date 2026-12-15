package com.beykus.beygram.ui.screens.chat

/**
 * Main-thread owner of an ordinary camera screen's provider request. Failure releases the request for explicit retry.
 * Closing the screen invalidates callbacks without cancelling the shared process-wide CameraX initialization.
 */
internal class CameraProviderStartup<T>(
    private val request: ((Result<T>) -> Unit) -> Unit,
    private val onReady: (T) -> Unit,
    private val onFailure: (Throwable) -> Unit,
) {
    private var inFlight: Any? = null
    private var ready = false
    private var closed = false

    fun start() {
        if (ready || closed || inFlight != null) return
        val attempt = Any()
        inFlight = attempt
        request { result ->
            if (inFlight === attempt) {
                inFlight = null
                result.fold(
                    onSuccess = { provider ->
                        ready = true
                        onReady(provider)
                    },
                    onFailure = onFailure,
                )
            }
        }
    }

    fun close() {
        closed = true
        inFlight = null
    }
}
