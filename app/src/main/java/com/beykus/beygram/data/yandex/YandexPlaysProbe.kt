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
 * it; clid is 0 until its value is known (#1287 comment 7319143840).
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
