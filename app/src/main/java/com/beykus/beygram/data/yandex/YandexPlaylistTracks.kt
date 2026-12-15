package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.MusicProviderFailure
import org.json.JSONArray
import org.json.JSONObject

/** A track as a playlist change names it: its id and, when known, its album. */
internal data class YandexPlaylistTrack(val id: String, val albumId: String?)

/** The result of a playlist track change. */
internal sealed interface YandexChangeOutcome {
    /** The change was applied; [header] carries the new revision. */
    data class Changed(val header: YandexPlaylistHeader) : YandexChangeOutcome

    /** The revision was stale (HTTP 412). Reread the playlist and count the indexes again. */
    object RevisionConflict : YandexChangeOutcome

    data class Failed(val failure: MusicProviderFailure) : YandexChangeOutcome
}

/** An insert of [tracks] before index [at] of the snapshot. Indexes are 0-based. */
internal fun playlistInsertOp(at: Int, tracks: List<YandexPlaylistTrack>): JSONObject {
    require(at >= 0) { "insert index must not be negative" }
    require(tracks.isNotEmpty()) { "an insert needs at least one track" }
    val items = JSONArray()
    tracks.forEach { track ->
        items.put(JSONObject().put("id", track.id).also { o -> track.albumId?.takeIf { it.isNotBlank() }?.let { o.put("albumId", it) } })
    }
    return JSONObject().put("op", "insert").put("at", at).put("tracks", items)
}

/** A delete of the snapshot's tracks from index [from] up to, not including, [to]. */
internal fun playlistDeleteOp(from: Int, to: Int): JSONObject {
    require(from >= 0 && to > from) { "a delete needs 0 <= from < to" }
    return JSONObject().put("op", "delete").put("from", from).put("to", to)
}

/** The `diff` form field: the operations as one JSON array, sent as a string. */
internal fun playlistDiff(ops: List<JSONObject>): JSONArray {
    val array = JSONArray()
    ops.forEach { array.put(it) }
    return array
}

/**
 * Classifies a change answer: 412 is a revision conflict, any other non-2xx a failure, and a 2xx must carry the header
 * (`kind` and `revision`), else the shape changed.
 */
internal fun classifyChangeAnswer(code: Int, body: String): YandexChangeOutcome = when {
    code == 412 -> YandexChangeOutcome.RevisionConflict
    code !in 200..299 -> YandexChangeOutcome.Failed(YandexAuth.failureForCode(code))
    else -> {
        val header = try {
            parsePlaylistHeader(JSONObject(body))
        } catch (e: org.json.JSONException) {
            null
        }
        header?.let { YandexChangeOutcome.Changed(it) }
            ?: YandexChangeOutcome.Failed(MusicProviderFailure.ServiceChanged)
    }
}
