package com.beykus.beygram.playback

/**
 * Where a track was started from. It becomes the `from` field of a Yandex listening report (#1287 comments 7318596979 and
 * 7319143840): `mobile-<page>-<card>-<launch>`. [page] is the screen (album, artist, user_playlists, own_playlists,
 * search, history, landing, home, ...), [card] the card the track was started from (track, album, artist, playlist,
 * search_results, ...), [launch] the launch action (`default`, or `assistant` for an automatic start).
 * A wave is a radio: its form takes the `radio-` prefix. The radio form is taken from the contract example and is to be
 * checked in the first live report.
 */
data class PlaybackLaunchContext(
    val page: String,
    val card: String,
    val launch: String = "default",
    val radio: Boolean = false,
) {
    /** The `from` value of a report for this context. */
    fun fromField(): String = (if (radio) "radio-mobile-" else "mobile-") + "$page-$card-$launch"
}
