package com.beykus.beygram.ui.screens.chat

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One main-thread gesture, owned by the active viewer/player instead of a detached coroutine. */
internal class VideoSpeedHold(
    private val scope: CoroutineScope,
    private val canBoost: () -> Boolean,
    private val onBoost: (Boolean) -> Unit,
) {
    private var press: Job? = null
    private var boosted = false

    fun start(): Job {
        stop()
        return scope.launch {
            delay(280L)
            if (canBoost()) {
                boosted = true
                onBoost(true)
            }
        }.also { press = it }
    }

    /** The last event of an old gesture cannot stop a newer gesture. */
    fun release(request: Job) {
        if (press === request) stop()
    }

    fun stop() {
        press?.cancel()
        press = null
        if (boosted) {
            boosted = false
            onBoost(false)
        }
    }
}
