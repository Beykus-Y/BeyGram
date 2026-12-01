package com.beykus.beygram.data.yandex

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val UTC_MILLIS: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

/** An epoch-millisecond moment as the `/plays` endpoint writes times: UTC with milliseconds. */
internal fun formatUtcMillis(ms: Long): String = UTC_MILLIS.format(Instant.ofEpochMilli(ms))

/**
 * The body of one `POST /plays` (`{"plays":[...]}`) for [events], in the order given. An event the server would drop
 * or misfile is left out rather than sent empty: it needs a `from`, a `playId`, the report time and the
 * `addTracksToPlayerTime`. Optional fields are left out when null. Sent only by [YandexPlaysSender].
 */
internal fun playsBody(events: List<YandexPlayEvent>): JSONObject {
    val plays = JSONArray()
    events.filter(::isSendable).forEach { plays.put(playJson(it)) }
    return JSONObject().put("plays", plays)
}

/** True when the server can take the event: the fields it requires are present. */
internal fun isSendable(event: YandexPlayEvent): Boolean =
    event.from.isNotBlank() &&
        event.playId.isNotBlank() &&
        event.trackId.isNotBlank() &&
        event.reportedAtMs != null &&
        !event.addTracksToPlayerTime.isNullOrBlank()

private fun playJson(event: YandexPlayEvent): JSONObject {
    val json = JSONObject()
        .put("playId", event.playId)
        .put("from", event.from)
        .put("context", event.context)
        .put("trackId", event.trackId)
        .put("startTimestamp", formatUtcMillis(event.startedAtMs))
        .put("timestamp", formatUtcMillis(event.reportedAtMs ?: event.startedAtMs))
        .put("totalPlayedSeconds", event.playedSeconds)
        .put("endPositionSeconds", event.endPositionSeconds)
        .put("trackLengthSeconds", event.trackLengthSeconds)
        .put("startPositionSeconds", event.startPositionSeconds)
        .put("seek", event.seek)
        .put("pause", event.pause)
        .put("isRepeated", event.isRepeated)
        .put("addTracksToPlayerTime", event.addTracksToPlayerTime)
    event.albumId?.takeIf { it.isNotBlank() }?.let { json.put("albumId", it) }
    event.playlistId?.takeIf { it.isNotBlank() }?.let { json.put("playlistId", it) }
    event.contextItem?.let { json.put("contextItem", it) }
    event.changeReason?.let { json.put("changeReason", it) }
    event.radioSessionId?.let { json.put("radioSessionId", it) }
    event.batchId?.let { json.put("batchId", it) }
    return json
}
