package com.beykus.beygram.data.yandex

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val UTC_MILLIS: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

/**
 * The body of one `POST /plays` (`{"plays":[...]}`) for [events], in the order given. Optional fields are left out when
 * they are null, as the other clients do. Not sent by any code yet: the request identity is decided in a later step.
 */
internal fun playsBody(events: List<YandexPlayEvent>): JSONObject {
    val plays = JSONArray()
    events.forEach { plays.put(playJson(it)) }
    return JSONObject().put("plays", plays)
}

private fun playJson(event: YandexPlayEvent): JSONObject {
    val json = JSONObject()
        .put("playId", event.playId)
        .put("from", event.from)
        .put("context", event.context)
        .put("trackId", event.trackId)
        .put("startTimestamp", UTC_MILLIS.format(Instant.ofEpochMilli(event.startedAtMs)))
        .put("timestamp", UTC_MILLIS.format(Instant.ofEpochMilli(event.startedAtMs + (event.playedSeconds * 1000).toLong())))
        .put("totalPlayedSeconds", event.playedSeconds)
        .put("endPositionSeconds", event.endPositionSeconds)
        .put("trackLengthSeconds", event.trackLengthSeconds)
        .put("startPositionSeconds", event.startPositionSeconds)
        .put("seek", event.seek)
        .put("pause", event.pause)
        .put("isRepeated", event.isRepeated)
    event.albumId?.takeIf { it.isNotBlank() }?.let { json.put("albumId", it) }
    event.contextItem?.let { json.put("contextItem", it) }
    event.changeReason?.let { json.put("changeReason", it) }
    event.radioSessionId?.let { json.put("radioSessionId", it) }
    event.batchId?.let { json.put("batchId", it) }
    return json
}
