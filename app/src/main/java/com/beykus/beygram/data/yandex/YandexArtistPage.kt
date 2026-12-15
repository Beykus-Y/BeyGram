package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.ProviderAlbum
import com.beykus.beygram.data.music.provider.ProviderArtistRef
import com.beykus.beygram.data.music.provider.ProviderPlaylist
import com.beykus.beygram.data.music.provider.ProviderTrack
import org.json.JSONArray
import org.json.JSONObject

/**
 * One artist's page: the artist, popular tracks, albums and similar artists. [listeners] is `stats.lastMonthListeners`
 * and [bio] is `artist.description.text`. The shape is cross-checked against other clients (#1287 comment 7309295938,
 * §4); not yet a live answer, so every section is read defensively.
 */
internal data class YandexArtistPage(
    val id: String,
    val name: String,
    val coverUrl: String?,
    val popularTracks: List<ProviderTrack>,
    val albums: List<ProviderAlbum>,
    val similarArtists: List<ProviderArtistRef>,
    val listeners: Long? = null,
    val bio: String? = null,
    val alsoAlbums: List<ProviderAlbum> = emptyList(),
    val playlists: List<ProviderPlaylist> = emptyList(),
)

/**
 * Reads an artist page answer. Returns null when the artist itself is missing or has no id or name. A missing or
 * malformed section is empty, and each section keeps at most [limit] entries.
 */
internal fun YandexApi.parseArtistPage(root: JSONObject, limit: Int): YandexArtistPage? {
    val cap = limit.coerceAtLeast(0)
    val result = root.result()
    val artist = result.optJSONObject("artist") ?: return null
    val id = artist.idOf("id") ?: return null
    val name = artist.optionalString("name") ?: return null

    fun objects(key: String): List<JSONObject> {
        val array = result.optJSONArray(key) ?: JSONArray()
        return (0 until array.length()).mapNotNull { array.optJSONObject(it) }
    }

    val popularTracks = objects("popularTracks").mapNotNull { parseTrack(it) }.take(cap)
    val albums = objects("albums").mapNotNull { parseAlbum(it) }.take(cap)
    val alsoAlbums = objects("alsoAlbums").mapNotNull { parseAlbum(it) }.take(cap)
    val playlists = objects("playlists").mapNotNull { parsePlaylist(it, uid = "") }.take(cap)
    val similarArtists = objects("similarArtists").mapNotNull { item ->
        val similarId = item.idOf("id") ?: return@mapNotNull null
        val similarName = item.optionalString("name") ?: return@mapNotNull null
        ProviderArtistRef(similarId, similarName)
    }.take(cap)
    val stats = result.optJSONObject("stats")
    val listeners = stats?.takeIf { it.has("lastMonthListeners") && !it.isNull("lastMonthListeners") }
        ?.optLong("lastMonthListeners")?.takeIf { it > 0 }
    return YandexArtistPage(
        listeners = listeners,
        bio = artist.optJSONObject("description")?.optionalString("text")?.takeIf { it.isNotBlank() },
        id = id,
        name = name,
        coverUrl = coverUrl(artist.optJSONObject("cover")?.optionalString("uri")),
        popularTracks = popularTracks,
        albums = albums,
        similarArtists = similarArtists,
        alsoAlbums = alsoAlbums,
        playlists = playlists,
    )
}
