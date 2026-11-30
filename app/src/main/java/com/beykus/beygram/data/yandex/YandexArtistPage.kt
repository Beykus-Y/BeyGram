package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.ProviderAlbum
import com.beykus.beygram.data.music.provider.ProviderArtistRef
import com.beykus.beygram.data.music.provider.ProviderTrack
import org.json.JSONArray
import org.json.JSONObject

/**
 * One artist's page: the artist, popular tracks, albums and similar artists. The request path and the fields are not
 * yet checked against the live API («не проверено»), so every section is read defensively.
 */
internal data class YandexArtistPage(
    val id: String,
    val name: String,
    val coverUrl: String?,
    val popularTracks: List<ProviderTrack>,
    val albums: List<ProviderAlbum>,
    val similarArtists: List<ProviderArtistRef>,
)

/** A non-blank string field, or null when it is absent, JSON null or blank. */
private fun JSONObject.optionalText(key: String): String? =
    if (has(key) && !isNull(key)) optString(key).takeIf { it.isNotBlank() } else null

/**
 * Reads an artist page answer. Returns null when the artist itself is missing or has no id or name. A missing or
 * malformed section is empty, and each section keeps at most [limit] entries.
 */
internal fun YandexApi.parseArtistPage(root: JSONObject, limit: Int): YandexArtistPage? {
    val cap = limit.coerceAtLeast(0)
    val result = root.result()
    val artist = result.optJSONObject("artist") ?: return null
    val id = artist.idOf("id") ?: return null
    val name = artist.optionalText("name") ?: return null

    fun objects(key: String): List<JSONObject> {
        val array = result.optJSONArray(key) ?: JSONArray()
        return (0 until array.length()).mapNotNull { array.optJSONObject(it) }
    }

    val popularTracks = objects("popularTracks").mapNotNull { parseTrack(it) }.take(cap)
    val albums = objects("albums").mapNotNull { parseAlbum(it) }.take(cap)
    val similarArtists = objects("similarArtists").mapNotNull { item ->
        val similarId = item.idOf("id") ?: return@mapNotNull null
        val similarName = item.optionalText("name") ?: return@mapNotNull null
        ProviderArtistRef(similarId, similarName)
    }.take(cap)
    return YandexArtistPage(
        id = id,
        name = name,
        coverUrl = coverUrl(artist.optJSONObject("cover")?.optionalText("uri")),
        popularTracks = popularTracks,
        albums = albums,
        similarArtists = similarArtists,
    )
}
