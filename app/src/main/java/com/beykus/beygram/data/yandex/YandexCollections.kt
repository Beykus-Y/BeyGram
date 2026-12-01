package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.ProviderAlbum
import com.beykus.beygram.data.music.provider.ProviderPlaylist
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
    val array = result.optJSONArray("items") ?: JSONArray()
    val items = (0 until array.length()).mapNotNull { index ->
        array.optJSONObject(index)?.let { collectionItemOf(it, uid) }
    }.take(limit.coerceAtLeast(0))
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
