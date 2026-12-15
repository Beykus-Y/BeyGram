package com.beykus.beygram.ui.screens.chat

import android.os.SystemClock
import android.util.Log

/** One opt-in attempt. The only cross-thread event is the first non-empty PCM callback. */
internal class DictationCaptureTiming(private val clockNanos: () -> Long) {
    private val requestAt = clockNanos()
    private var pcmAt: Long? = null
    private var partialAt: Long? = null
    private var finishAt: Long? = null
    private var reported = false

    @Synchronized
    fun firstPcm() {
        if (pcmAt == null) pcmAt = clockNanos()
    }

    @Synchronized
    fun firstPartial() {
        if (partialAt == null) partialAt = clockNanos()
    }

    @Synchronized
    fun finishRequested() {
        if (finishAt == null) finishAt = clockNanos()
    }

    @Synchronized
    fun draftCommitted(): DictationTimingSample? {
        val finish = finishAt ?: return null
        val pcm = pcmAt ?: return null
        if (reported || pcm > finish) return null
        reported = true
        val partial = partialAt?.takeIf { it >= pcm && it <= finish }
        return DictationTimingSample(
            requestToFirstPcmMs = (pcm - requestAt) / NS_PER_MS,
            pcmToFirstPartialMs = partial?.let { (it - pcm) / NS_PER_MS },
            stopToDraftMs = (clockNanos() - finish) / NS_PER_MS,
        )
    }

    private companion object {
        const val NS_PER_MS = 1_000_000L
    }
}

internal data class DictationTimingSample(
    val requestToFirstPcmMs: Long,
    val pcmToFirstPartialMs: Long?,
    val stopToDraftMs: Long,
)

/** Only duration fields; never export text, audio, account, chat or attempt identifiers. */
internal object DictationTimingLog {
    private const val TAG = "BGDictationTiming"

    fun start(): DictationCaptureTiming? =
        if (Log.isLoggable(TAG, Log.DEBUG)) DictationCaptureTiming(SystemClock::elapsedRealtimeNanos)
        else null

    fun draftCommitted(timing: DictationCaptureTiming) {
        if (!Log.isLoggable(TAG, Log.DEBUG)) return
        val sample = timing.draftCommitted() ?: return
        Log.d(
            TAG,
            "request_to_first_pcm_ms=${sample.requestToFirstPcmMs} " +
                "pcm_to_first_partial_ms=${sample.pcmToFirstPartialMs ?: "none"} " +
                "stop_to_draft_ms=${sample.stopToDraftMs}",
        )
    }
}
