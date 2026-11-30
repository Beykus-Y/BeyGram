package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.ProviderAlbum
import com.beykus.beygram.data.music.provider.ProviderPlaylist
import org.json.JSONArray
import org.json.JSONObject

/**
 * One artist hit of a multi-type search. The search endpoint's fields for artists are not yet checked against the live
 * API (the plan marks them «не проверено»), so this is read defensively.
 */
internal data class YandexSearchArtist(val id: String, val name: String, val coverUrl: String?)

/** Hits of one search, per section. Each section is empty when the answer has no such section. */
internal data class YandexSearchSections(
    val artists: List<YandexSearchArtist>,
    val albums: List<ProviderAlbum>,
    val playlists: List<ProviderPlaylist>,
)

/**
 * Reads the sections of a multi-type search answer: `artists`, `albums` and `playlists`, each with a `results` array.
 * Albums and playlists reuse the parsers of the existing endpoints. Each section keeps at most [limit] hits. Entries that
 * fail their own parser are skipped; a missing section is an empty list, never an error.
 */
/** A non-blank string field, or null when it is absent, JSON null or blank (optString would give the text "null"). */
private fun JSONObject.optionalText(key: String): String? =
    if (has(key) && !isNull(key)) optString(key).takeIf { it.isNotBlank() } else null

internal fun YandexApi.parseSearchSections(root: JSONObject, uid: String, limit: Int): YandexSearchSections {
    val cap = limit.coerceAtLeast(0)
    val result = root.result()
    fun section(name: String): JSONArray = result.optJSONObject(name)?.optJSONArray("results") ?: JSONArray()
    val artistArray = section("artists")
    val artists = (0 until artistArray.length()).mapNotNull { index ->
        val item = artistArray.optJSONObject(index) ?: return@mapNotNull null
        val id = item.idOf("id") ?: return@mapNotNull null
        val name = item.optionalText("name") ?: return@mapNotNull null
        YandexSearchArtist(id = id, name = name, coverUrl = coverUrl(item.optJSONObject("cover")?.optionalText("uri")))
    }.take(cap)
    val albumArray = section("albums")
    val albums = (0 until albumArray.length()).mapNotNull { index ->
        albumArray.optJSONObject(index)?.let { parseAlbum(it) }
    }.take(cap)
    val playlistArray = section("playlists")
    val playlists = (0 until playlistArray.length()).mapNotNull { index ->
        playlistArray.optJSONObject(index)?.let { parsePlaylist(it, uid) }
    }.take(cap)
    return YandexSearchSections(artists = artists, albums = albums, playlists = playlists)
}
