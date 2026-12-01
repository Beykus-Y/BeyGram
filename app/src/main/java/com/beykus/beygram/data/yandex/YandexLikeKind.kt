package com.beykus.beygram.data.yandex

/**
 * The collections a user can like on the service, with the path segment and the camelCase form key of each
 * (#1287 comment 7319143840). The same style is used for every key: the official client's camelCase, not the kebab
 * style of the other clients.
 */
internal enum class YandexLikeKind(val path: String, val formKey: String) {
    ALBUM("albums", "albumIds"),
    ARTIST("artists", "artistIds"),
    PLAYLIST("playlists", "playlistIds"),
    ;

    companion object {
        /** The id of a playlist as the likes endpoints take it: `uid:kind`. */
        fun playlistId(uid: String, kind: String): String = "$uid:$kind"
    }
}
