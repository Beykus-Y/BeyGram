package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.ProviderAlbum
import com.beykus.beygram.data.music.provider.ProviderTrack
import com.beykus.beygram.data.music.provider.ProviderPlaylist
import org.json.JSONArray
import org.json.JSONObject

/**
 * One artist hit of a multi-type search. The search endpoint's fields for artists are not yet checked against the live
 * API (the plan marks them «не проверено»), so this is read defensively.
 */
internal data class YandexSearchArtist(val id: String, val name: String, val coverUrl: String?)

/** Tracks and sections of one `type=all` search (DEV). */
internal data class YandexSearchAll(val tracks: List<ProviderTrack>, val sections: YandexSearchSections)

/** Hits of one search, per section. Each section is empty when the answer has no such section. */
internal data class YandexSearchSections(
    val artists: List<YandexSearchArtist>,
    val albums: List<ProviderAlbum>,
    val playlists: List<ProviderPlaylist>,
)

/** The search types the catalog can page through. [wire] is the `type` query value the service expects. */
internal enum class YandexSearchType(val wire: String, val sectionKey: String) {
    TRACK("track", "tracks"),
    ARTIST("artist", "artists"),
    ALBUM("album", "albums"),
    PLAYLIST("playlist", "playlists");

    companion object {
        fun fromWire(value: String): YandexSearchType? = entries.firstOrNull { it.wire == value }
    }
}

/**
 * One page of a single-type search. Only the list matching [type] is filled; the rest stay empty. [total] is the
 * service's count for the whole query and [perPage] the page size it used, so the caller knows when to stop paging.
 */
internal data class YandexSearchPage(
    val type: YandexSearchType,
    val tracks: List<ProviderTrack> = emptyList(),
    val artists: List<YandexSearchArtist> = emptyList(),
    val albums: List<ProviderAlbum> = emptyList(),
    val playlists: List<ProviderPlaylist> = emptyList(),
    val total: Int = 0,
    val perPage: Int = 0,
)

/**
 * Reads the sections of a multi-type search answer: `artists`, `albums` and `playlists`, each with a `results` array.
 * Albums and playlists reuse the parsers of the existing endpoints. Each section keeps at most [limit] hits. Entries that
 * fail their own parser are skipped; a missing section is an empty list, never an error.
 */
internal fun YandexApi.parseSearchSections(root: JSONObject, uid: String, limit: Int): YandexSearchSections {
    val cap = limit.coerceAtLeast(0)
    val result = root.result()
    fun section(name: String): JSONArray = result.optJSONObject(name)?.optJSONArray("results") ?: JSONArray()
    val artistArray = section("artists")
    val artists = (0 until artistArray.length()).mapNotNull { index ->
        artistArray.optJSONObject(index)?.let { parseSearchArtist(it) }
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

/**
 * One artist hit: id, name and a cover. The cover is `cover.uri`, falling back to the absolute `ogImage` the service
 * gives some artists (as the other clients do). Null when the entry has no id or name.
 */
internal fun YandexApi.parseSearchArtist(item: JSONObject): YandexSearchArtist? {
    val id = item.idOf("id") ?: return null
    val name = item.optionalString("name") ?: return null
    val cover = item.optJSONObject("cover")?.optionalString("uri") ?: item.optionalString("ogImage")
    return YandexSearchArtist(id = id, name = name, coverUrl = coverUrl(cover))
}

/**
 * Reads one page of a single-type search answer. The section named by [type] carries `{total, perPage, results[]}`;
 * a missing or malformed section gives an empty page, never an error. Each entry that fails its own parser is skipped.
 */
internal fun YandexApi.parseSearchPage(root: JSONObject, uid: String, type: YandexSearchType, limit: Int): YandexSearchPage {
    val cap = limit.coerceAtLeast(0)
    val section = root.result().optJSONObject(type.sectionKey)
    val array = section?.optJSONArray("results") ?: JSONArray()
    val total = section?.optInt("total", 0) ?: 0
    val perPage = section?.optInt("perPage", 0) ?: 0
    val items = (0 until array.length()).mapNotNull { array.optJSONObject(it) }
    return when (type) {
        YandexSearchType.TRACK -> YandexSearchPage(
            type = type,
            tracks = items.mapNotNull { parseTrack(it) }.take(cap),
            total = total, perPage = perPage,
        )
        YandexSearchType.ARTIST -> YandexSearchPage(
            type = type,
            artists = items.mapNotNull { parseSearchArtist(it) }.take(cap),
            total = total, perPage = perPage,
        )
        YandexSearchType.ALBUM -> YandexSearchPage(
            type = type,
            albums = items.mapNotNull { parseAlbum(it) }.take(cap),
            total = total, perPage = perPage,
        )
        YandexSearchType.PLAYLIST -> YandexSearchPage(
            type = type,
            playlists = items.mapNotNull { parsePlaylist(it, uid) }.take(cap),
            total = total, perPage = perPage,
        )
    }
}
