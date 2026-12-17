package com.beykus.beygram.diagnostics

import android.os.SystemClock
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderAudioTransport
import com.beykus.beygram.data.soundcloud.SoundCloudHttpClass
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Local, memory-only diagnostics. Deliberately not a source for the automatic diagnostics report or Logcat. */
internal class SoundCloudTraceBuffer(private val nowMs: () -> Long) {
    enum class Phase {
        Play, Resolve, TrackHttp, StreamHttp, Format, MediaHttp, FirstData, Ready, PositionAdvancing, Failed,
    }

    enum class PlayerFailure { Network, Http, Format, Decoder, Other }

    data class Entry(
        val attempt: Int,
        val elapsedMs: Long,
        val phase: Phase,
        val httpClass: SoundCloudHttpClass? = null,
        val transport: ProviderAudioTransport? = null,
        val providerFailure: MusicProviderFailure? = null,
        val playerFailure: PlayerFailure? = null,
    ) {
        // The typed producer API cannot carry URLs, IDs, user text, credentials or exception messages.
        fun line(): String = buildString {
            append("#").append(attempt).append("  +").append(elapsedMs).append(" ms  ").append(phase.name)
            val detail = httpClass?.name ?: transport?.name ?: providerFailure?.name ?: playerFailure?.name
            if (detail != null) append(" · ").append(detail)
        }
    }

    private val lock = Any()
    private var generation = 0
    private var serial = 0
    private val _enabled = MutableStateFlow(false)
    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val enabled = _enabled.asStateFlow()
    val entries = _entries.asStateFlow()

    fun setEnabled(value: Boolean) = synchronized(lock) {
        if (_enabled.value != value) {
            resetLocked()
            _enabled.value = value
        }
    }

    fun clear() = synchronized(lock) { resetLocked() }

    private fun resetLocked() {
        ++generation
        serial = 0
        _entries.value = emptyList()
    }

    fun newAttempt(manual: Boolean): Attempt? = synchronized(lock) {
        if (!_enabled.value) return@synchronized null
        Attempt(generation, ++serial, nowMs()).also { if (manual) it.step(Phase.Play) }
    }

    inner class Attempt internal constructor(
        private val epoch: Int,
        private val serial: Int,
        private val beganAt: Long,
    ) {
        private val seen = HashSet<Phase>()
        private var playingFrom: Long? = null

        fun step(phase: Phase) = add(phase, once = true)
        fun http(phase: Phase, value: SoundCloudHttpClass) = add(phase, http = value)
        fun format(value: ProviderAudioTransport) = add(Phase.Format, transport = value, once = true)
        fun providerFailure(value: MusicProviderFailure) = add(Phase.Failed, providerFailure = value)
        fun playerFailure(value: PlayerFailure) = add(Phase.Failed, playerFailure = value)

        fun playingAt(positionMs: Long) = synchronized(lock) {
            val start = playingFrom
            if (start == null) playingFrom = positionMs
            else if (positionMs > start) step(Phase.PositionAdvancing)
        }

        private fun add(
            phase: Phase,
            http: SoundCloudHttpClass? = null,
            transport: ProviderAudioTransport? = null,
            providerFailure: MusicProviderFailure? = null,
            playerFailure: PlayerFailure? = null,
            once: Boolean = false,
        ) = synchronized(lock) {
            if (!_enabled.value || epoch != generation || (once && !seen.add(phase))) return@synchronized
            val elapsed = (nowMs() - beganAt).coerceIn(0, MAX_ELAPSED_MS)
            _entries.value = (_entries.value + Entry(serial, elapsed, phase, http, transport, providerFailure, playerFailure))
                .takeLast(MAX_ENTRIES)
        }
    }

    private companion object {
        const val MAX_ENTRIES = 64
        const val MAX_ELAPSED_MS = 24 * 60 * 60 * 1_000L
    }
}

internal val SoundCloudPlaybackDiagnostics = SoundCloudTraceBuffer(SystemClock::elapsedRealtime)

/** A per-player-item token. It contains no track identity; on retry the next resolution gets a fresh attempt. */
internal class SoundCloudPlaybackTicket {
    @Volatile
    var current: SoundCloudTraceBuffer.Attempt? = null
        private set
    private var manualPending = false

    @Synchronized
    fun tap() {
        current = SoundCloudPlaybackDiagnostics.newAttempt(manual = true)
        manualPending = true
    }

    @Synchronized
    fun resolve(): SoundCloudTraceBuffer.Attempt? {
        if (!manualPending) current = SoundCloudPlaybackDiagnostics.newAttempt(manual = false)
        manualPending = false
        return current?.also { it.step(SoundCloudTraceBuffer.Phase.Resolve) }
    }
}
