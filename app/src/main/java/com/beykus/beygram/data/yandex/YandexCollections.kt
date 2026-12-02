package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.ProviderAlbum
import com.beykus.beygram.data.music.provider.ProviderPlaylist
import com.beykus.beygram.data.music.provider.ProviderTrack
import org.json.JSONArray
import org.json.JSONObject

/**
 * One entry of a landing collection block (`/landing/block/{id}/entities`). The `*_item` types are the skeleton family
 * and are not the same as the `/landing3` `entities` family. [Unknown] keeps an item whose type this build does not read,
 * so the screen can skip it without losing the block.
 */
internal sealed interface YandexCollectionItem {
    data class Album(val album: ProviderAlbum) : YandexCollectionItem
    data class Playlist(val playlist: ProviderPlaylist) : YandexCollectionItem

    /** A personal playlist such as «Плейлист дня»; [playlistType] and [idForFrom] are kept as sent. */
    data class PersonalPlaylist(
        val playlist: ProviderPlaylist,
        val playlistType: String?,
        val idForFrom: String?,
    ) : YandexCollectionItem

    data class Artist(val id: String, val name: String, val coverUrl: String?) : YandexCollectionItem

    /** A mix card; its covers are read whether the answer sends them as objects with `uri` or as plain strings. */
    data class Mix(val id: String, val title: String, val coverUrl: String?) : YandexCollectionItem

    data class ChartTrack(val track: ProviderTrack, val position: Int?) : YandexCollectionItem

    data class Wave(val title: String, val header: String?, val stationId: String, val coverUrl: String?) : YandexCollectionItem

    data class Unknown(val type: String) : YandexCollectionItem
}

/** A collection block: its title and items in server order. */
internal data class YandexCollectionBlock(val title: String?, val items: List<YandexCollectionItem>)

/**
 * Reads a `/landing/block/{id}/entities` answer: `{title, items: [{type, data}]}`. Each item keeps at most one parsed
 * payload; an item whose payload fails its own parser is skipped, an unknown type becomes [YandexCollectionItem.Unknown],
 * and a missing items array is an empty block. [limit] caps the list (a negative limit gives an empty list).
 */
internal fun YandexApi.parseCollectionEntities(root: JSONObject, uid: String, limit: Int): YandexCollectionBlock {
    val result = root.result()
    val cap = limit.coerceAtLeast(0)
    val array = result.optJSONArray("items")
    val items = if (array != null) {
        (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.let { collectionItemOf(it, uid) }
        }
    } else {
        val chartTracks = result.optJSONObject("chart")?.optJSONArray("tracks")
        val waves = result.optJSONArray("waves")
        when {
            chartTracks != null -> (0 until chartTracks.length()).mapNotNull { i ->
                val entry = chartTracks.optJSONObject(i) ?: return@mapNotNull null
                val track = entry.optJSONObject("track")?.let { parseTrack(it) } ?: return@mapNotNull null
                val pos = entry.optJSONObject("chart")?.optInt("position", 0)?.takeIf { it > 0 }
                YandexCollectionItem.ChartTrack(track, pos)
            }
            waves != null -> (0 until waves.length()).flatMap { g ->
                val group = waves.optJSONObject(g) ?: return@flatMap emptyList()
                val groupItems = group.optJSONArray("items") ?: return@flatMap emptyList()
                (0 until groupItems.length()).mapNotNull { i ->
                    val w = groupItems.optJSONObject(i) ?: return@mapNotNull null
                    val stationId = w.optionalString("stationId") ?: return@mapNotNull null
                    val title = w.optionalString("title") ?: w.optionalString("header") ?: return@mapNotNull null
                    YandexCollectionItem.Wave(
                        title = title,
                        header = w.optionalString("header"),
                        stationId = stationId,
                        coverUrl = coverUrl(w.optionalString("backgroundImageUrl")),
                    )
                }
            }
            else -> emptyList()
        }
    }.take(cap)
    return YandexCollectionBlock(title = result.optionalString("title"), items = items)
}

/**
 * Reads the `newReleases` array of a new-releases block: each entry carries an `album`, parsed with the album parser.
 * Entries whose album does not parse are skipped; a missing array is an empty list.
 */
internal fun YandexApi.parseNewReleases(root: JSONObject, limit: Int): List<ProviderAlbum> {
    val array = root.result().optJSONArray("newReleases") ?: JSONArray()
    return (0 until array.length()).mapNotNull { index ->
        array.optJSONObject(index)?.optJSONObject("album")?.let { parseAlbum(it) }
    }.take(limit.coerceAtLeast(0))
}

/** One `/landing/block/{id}/entities` item by its type; null when the item has no type or a known type fails its parser. */
private fun YandexApi.collectionItemOf(item: JSONObject, uid: String): YandexCollectionItem? {
    val type = item.optionalString("type") ?: return null
    val data = item.optJSONObject("data") ?: JSONObject()
    return when (type) {
        "album_item" -> data.optJSONObject("album")?.let { parseAlbum(it) }?.let { YandexCollectionItem.Album(it) }
        "playlist_item" -> data.optJSONObject("playlist")?.let { parsePlaylist(it, uid) }
            ?.let { YandexCollectionItem.Playlist(it) }
        "personal_playlist_item" -> data.optJSONObject("playlist")?.let { parsePlaylist(it, uid) }?.let {
            YandexCollectionItem.PersonalPlaylist(
                playlist = it,
                playlistType = data.optionalString("playlist_type"),
                idForFrom = data.optionalString("id_for_from"),
            )
        }
        "artist_item" -> data.optJSONObject("artist")?.let { artist ->
            val id = artist.idOf("id") ?: return@let null
            val name = artist.optionalString("name") ?: return@let null
            YandexCollectionItem.Artist(
                id = id,
                name = name,
                coverUrl = coverUrl(artist.optJSONObject("cover")?.optionalString("uri")),
            )
        }
        "mix_card_item" -> {
            val id = data.idOf("id") ?: return null
            val title = data.optionalString("title") ?: return null
            YandexCollectionItem.Mix(id = id, title = title, coverUrl = firstCoverUri(data.optJSONArray("covers")))
        }
        "track_item" -> data.optJSONObject("track")?.let { parseTrack(it) }?.let {
            YandexCollectionItem.ChartTrack(it, position = null)
        }
        else -> YandexCollectionItem.Unknown(type)
    }
}

/** The first cover of a mix card: an object with `uri`, or a plain string (the two shapes seen in the contract). */
private fun firstCoverUri(covers: JSONArray?): String? {
    if (covers == null || covers.length() == 0) return null
    val first = covers.opt(0)
    val raw = when (first) {
        is JSONObject -> first.optionalString("uri")
        is String -> first.takeIf { it.isNotBlank() }
        else -> null
    }
    return coverUrl(raw)
}
