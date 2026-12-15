package com.beykus.beygram.data.yandex

import android.content.Context
import com.beykus.beygram.BuildConfig
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.MusicProviders
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.playback.PlaybackEngine
import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.playback.YandexTrackResolver
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.random.Random

/** A listen shorter than this is not reported (the official client's listen threshold). */
internal const val YANDEX_LISTEN_MIN_MS = 30_000L

/** A position step larger than this is a seek, not played time, and is not counted. */
internal const val YANDEX_LISTEN_MAX_STEP_MS = 5_000L

/** `from` for a listen with no launch context. Not confirmed against a live report: the context field carries the real one. */
internal const val YANDEX_LISTEN_DEFAULT_FROM = "mobile-other-default"

/**
 * Turns the playback state into one listening report per listen: the seconds actually played, the position reached, and
 * whether it ended. A listen is one playback occurrence; it is reported when it ends (the track ends, the next track
 * starts, or playback stops). [playId] and [addTracksToPlayerTime] are fixed for the listen. Start and pause reports are
 * not sent yet.
 */
internal class YandexListenTracker(
    private val queue: YandexPlaysQueue,
    private val clock: () -> Long = System::currentTimeMillis,
    private val random: Random = Random.Default,
) {
    private class Listen(
        val occurrenceId: String,
        val trackId: String,
        val from: String,
        val playId: String,
        val startedAtMs: Long,
        val addTracksToPlayerTime: String,
    ) {
        var playedMs = 0L
        var lastPositionMs = 0L
        var lengthMs = 0L
    }

    private var current: Listen? = null

    /** Feeds one playback state. Returns true when a report was queued by it. */
    fun onState(item: PlaybackItem?, trackId: String?, playing: Boolean, positionMs: Long, durationMs: Long): Boolean {
        if (item == null || trackId == null) return end()
        var reported = false
        if (current?.occurrenceId != item.occurrenceId || repeatedFromTheStart(current, positionMs)) {
            reported = end()
            val now = clock()
            current = Listen(
                occurrenceId = item.occurrenceId,
                trackId = trackId,
                from = item.launchContext?.fromField() ?: YANDEX_LISTEN_DEFAULT_FROM,
                playId = UUID.randomUUID().toString(),
                startedAtMs = now,
                addTracksToPlayerTime = newAddTracksToPlayerTime(now / 1_000L, random),
            )
        }
        val listen = current ?: return reported
        if (durationMs > 0L) listen.lengthMs = durationMs
        if (playing) {
            val step = positionMs - listen.lastPositionMs
            if (step in 1L..YANDEX_LISTEN_MAX_STEP_MS) listen.playedMs += step
        }
        listen.lastPositionMs = positionMs
        return reported
    }

    /**
     * Repeat-one plays the same occurrence again: the position goes from the end back to the start. That is a new listen,
     * so the finished one is reported and the repeat is counted from zero.
     */
    private fun repeatedFromTheStart(listen: Listen?, positionMs: Long): Boolean =
        listen != null &&
            listen.lengthMs > 0L &&
            listen.lastPositionMs >= listen.lengthMs - 1_000L &&
            positionMs < YANDEX_LISTEN_MAX_STEP_MS

    /** Ends the listen in progress. It is queued only when it was long enough. Returns true when queued. */
    fun end(): Boolean {
        val listen = current ?: return false
        current = null
        if (listen.playedMs < YANDEX_LISTEN_MIN_MS) return false
        val finished = listen.lengthMs > 0L && listen.lastPositionMs >= listen.lengthMs - 1_000L
        return queue.offer(
            YandexPlayEvent(
                trackId = listen.trackId,
                albumId = null,
                startedAtMs = listen.startedAtMs,
                playedSeconds = listen.playedMs / 1_000.0,
                playId = listen.playId,
                from = listen.from,
                context = "other",
                endPositionSeconds = listen.lastPositionMs / 1_000.0,
                trackLengthSeconds = listen.lengthMs / 1_000.0,
                startPositionSeconds = 0.0,
                changeReason = if (finished) "finish" else null,
                reportedAtMs = clock(),
                addTracksToPlayerTime = listen.addTracksToPlayerTime,
            ),
        )
    }
}

/**
 * Sends listening reports for Yandex tracks, automatically, in the DEV channel only and only while
 * [yandexPlaysSendAllowed] is true. Started once per process from the Yandex playback path.
 */
internal object YandexListenFeed {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val queue = YandexPlaysQueue()
    private val tracker = YandexListenTracker(queue)
    private var sender: YandexPlaysSender? = null
    private var started = false

    @Synchronized
    fun start(context: Context) {
        if (started) return
        if (!yandexPlaysSendAllowed(BuildConfig.APPLICATION_ID)) return
        started = true
        val app = context.applicationContext
        sender = YandexPlaysSender(queue) { batch -> sendBatch(app, batch) }
        scope.launch {
            PlaybackEngine.state.collect { state ->
                val item = state.item
                val reported = tracker.onState(
                    item = item,
                    trackId = item?.let { YandexTrackResolver.trackIdOf(it.key) },
                    playing = state.playing,
                    positionMs = state.positionMs,
                    durationMs = state.durationMs,
                )
                if (reported) drain()
            }
        }
    }

    private fun drain() {
        scope.launch(Dispatchers.IO) {
            val sending = sender ?: return@launch
            synchronized(sending) { sending.drain() }
        }
    }

    private fun sendBatch(app: Context, batch: List<YandexPlayEvent>): ProviderResult<Unit> {
        val provider = MusicProviders.yandex(app) as? YandexMusicProvider
            ?: return ProviderResult.Failure(MusicProviderFailure.Unavailable)
        val nowMs = System.currentTimeMillis()
        val report = runBlocking { provider.playsReport(batch, nowMs, yandexDeviceHeaderFor(app)) }
        return when (report) {
            is ProviderResult.Failure -> report
            is ProviderResult.Success -> {
                val answer = report.value ?: return ProviderResult.Failure(MusicProviderFailure.Network)
                if (answer.code in 200..299) ProviderResult.Success(Unit)
                else ProviderResult.Failure(YandexAuth.failureForCode(answer.code))
            }
        }
    }
}
