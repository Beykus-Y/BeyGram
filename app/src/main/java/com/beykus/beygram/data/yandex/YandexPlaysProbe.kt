package com.beykus.beygram.data.yandex

import android.content.Context
import android.os.Build
import com.beykus.beygram.data.update.UpdateChannel
import com.beykus.beygram.data.update.updateChannelFor
import java.util.Locale
import java.util.UUID
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * The `from` of the DEV probe. Clearly a test, so a probe in the account's history can be told apart from a real listen.
 * The server does not check `from` against a list (#1287 comment 7319143840), so a probe is accepted as any listen.
 */
internal const val YANDEX_PLAYS_PROBE_FROM = "mobile-debug-probe-default"

/** The probe is an explicit action, so only the DEV channel may run it. It does not need the send switch. */
internal fun yandexPlaysProbeAllowed(packageName: String): Boolean =
    updateChannelFor(packageName) == UpdateChannel.DevBeta

/**
 * One probe listen of [trackId]: 30 seconds, finished now, with the probe's `from`. Every field the server needs is set;
 * `trackLengthSeconds` is the played length, because the track's real length is not known here.
 */
internal fun yandexPlaysProbeEvent(trackId: String, nowMs: Long, random: Random = Random.Default): YandexPlayEvent =
    YandexPlayEvent(
        trackId = trackId,
        albumId = null,
        startedAtMs = nowMs - PROBE_PLAYED_MS,
        playedSeconds = PROBE_PLAYED_SECONDS,
        playId = UUID.randomUUID().toString(),
        from = YANDEX_PLAYS_PROBE_FROM,
        context = "other",
        endPositionSeconds = PROBE_PLAYED_SECONDS,
        trackLengthSeconds = PROBE_PLAYED_SECONDS,
        startPositionSeconds = 0.0,
        changeReason = "finish",
        reportedAtMs = nowMs,
        addTracksToPlayerTime = newAddTracksToPlayerTime(nowMs / 1000L, random),
    )

/**
 * The device header for this install. uuid and device_id are the stored Yandex device id (the one sign-in sends), and the
 * device fields come from this device. display_size is the diagonal in inches, one decimal, as the official client shows
 * it; clid is [YANDEX_CLID] (#1287 comment 7319504492).
 */
internal fun yandexDeviceHeaderFor(context: Context): String {
    val metrics = context.resources.displayMetrics
    val widthIn = metrics.widthPixels / metrics.xdpi.toDouble()
    val heightIn = metrics.heightPixels / metrics.ydpi.toDouble()
    return yandexDeviceHeader(
        deviceId = YandexSessionStore(context).deviceId(),
        manufacturer = Build.MANUFACTURER,
        model = Build.MODEL,
        osVersion = Build.VERSION.RELEASE,
        displaySize = String.format(Locale.US, "%.1f", sqrt(widthIn * widthIn + heightIn * heightIn)),
        dpi = metrics.densityDpi,
    )
}

/**
 * Sends one probe listen and returns a short, token-free line for the person: the HTTP status, or that the network failed.
 * The server's body is not shown.
 */
internal fun probePlays(api: YandexApi, token: String, trackId: String, deviceHeader: String, nowMs: Long): String {
    val event = yandexPlaysProbeEvent(trackId, nowMs)
    val status = api.playsStatus(token, listOf(event), nowMs, deviceHeader)
    return if (status == null) "Network error, nothing was recorded" else "HTTP $status"
}

private const val PROBE_PLAYED_SECONDS = 30.0
private const val PROBE_PLAYED_MS = 30_000L

/** The answer of one `/plays` request as the DEV debug button shows it: the status and the redacted body. */
internal data class YandexPlaysReport(val code: Int, val body: String)

/** The most body characters the debug line shows. */
internal const val PLAYS_REPORT_BODY_LIMIT = 600

/** Removes the token from a server body and caps its length, so the debug line shows the answer and no sign-in data. */
internal fun redactPlaysBody(body: String, token: String): String {
    val masked = if (token.isEmpty()) body else body.replace(token, "[redacted]")
    return if (masked.length <= PLAYS_REPORT_BODY_LIMIT) masked else masked.take(PLAYS_REPORT_BODY_LIMIT) + "…"
}

/** The shortest listen the debug button sends: the same 30 seconds the official client counts as a listen. */
internal const val DEBUG_LISTEN_MIN_MS = 30_000L

/**
 * One real listen for the DEV debug button: the track and the seconds actually played. It is a "finish" report only when
 * the track played to its end; otherwise its change reason is null, as a pause report has.
 */
internal fun yandexDebugListenEvent(
    trackId: String,
    playedSeconds: Double,
    lengthSeconds: Double,
    from: String,
    nowMs: Long,
    random: Random = Random.Default,
): YandexPlayEvent {
    val finished = lengthSeconds > 0.0 && playedSeconds >= lengthSeconds - 1.0
    return YandexPlayEvent(
        trackId = trackId,
        albumId = null,
        startedAtMs = nowMs - (playedSeconds * 1_000.0).toLong(),
        playedSeconds = playedSeconds,
        playId = UUID.randomUUID().toString(),
        from = from,
        context = "other",
        endPositionSeconds = playedSeconds,
        trackLengthSeconds = lengthSeconds,
        startPositionSeconds = 0.0,
        changeReason = if (finished) "finish" else null,
        reportedAtMs = nowMs,
        addTracksToPlayerTime = newAddTracksToPlayerTime(nowMs / 1_000L, random),
    )
}

/**
 * Lets each listen be sent at most once by the DEV debug button. Keyed by the playback occurrence, so a second tap on the
 * same listen sends nothing. Lives as long as the process.
 */
internal object YandexDebugListenGate {
    private val sent = HashSet<String>()

    @Synchronized
    fun claim(listenKey: String): Boolean = sent.add(listenKey)
}

/** What the debug button shows after a tap. [Answer] carries the server's status and redacted body. */
internal sealed interface DebugListenOutcome {
    object NoYandexTrack : DebugListenOutcome
    object TooShort : DebugListenOutcome
    object AlreadySent : DebugListenOutcome
    object Unavailable : DebugListenOutcome
    object Network : DebugListenOutcome
    data class Answer(val code: Int, val body: String) : DebugListenOutcome
}
