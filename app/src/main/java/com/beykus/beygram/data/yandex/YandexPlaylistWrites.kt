package com.beykus.beygram.data.yandex

import org.json.JSONObject

/**
 * The header a playlist write answers with (`PlaylistHeaderDto`, #1287 comment 7319143840). [kind] names the playlist and
 * [revision] is the version its track indexes are counted from: the next write to its tracks needs it.
 */
internal data class YandexPlaylistHeader(val kind: String, val revision: Long)

/** Reads the header out of a write's answer. A missing `kind` or `revision` is not a header: null. */
internal fun parsePlaylistHeader(root: JSONObject): YandexPlaylistHeader? {
    val result = root.result()
    val kind = result.idOf("kind") ?: return null
    if (!result.has("revision")) return null
    return YandexPlaylistHeader(kind = kind, revision = result.optLong("revision", -1L).takeIf { it >= 0L } ?: return null)
}
