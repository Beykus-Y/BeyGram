package com.beykus.beygram.ui.screens.music

import android.content.Context
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.beykus.beygram.ui.screens.music.soundcloud.SoundCloudMusicHost
import com.beykus.beygram.ui.screens.music.yandex.YandexMusicHost
import com.beykus.beygram.data.music.provider.MusicProviderAccount
import com.beykus.beygram.data.music.provider.ProviderPlaylist
import com.beykus.beygram.data.music.provider.ProviderTrack

/**
 * Music-screen UI of an optional music source, shared by DEV and Stable.
 * The source hides its entry points when it is not configured.
 */
interface ProviderMusicHost {
    /**
     * Whether this build can reach the source at all, for example has its sign-in keys. When it cannot, the music
     * screen shows no tab for it instead of a sign-in that leads nowhere.
     */
    fun isAvailable(context: Context): Boolean = true

    /**
     * Results of [query] from this source as one section of the music search (see [MusicSearchSection]). Draws
     * nothing when the source is not signed in or the query is blank. [limit] shows only the first rows in a card,
     * for the overview, and [onMore] then opens the full list; [limit] null draws every result without a card.
     * [onPlay] starts a list at an index; null means the rows cannot play yet.
     */
    @Composable
    fun SearchResults(
        query: String,
        onPlay: ((List<ProviderTrack>, Int) -> Unit)?,
        limit: Int?,
        onMore: (() -> Unit)?
    )

    /** Short name of this source on the source switch of the music screen. */
    @Composable
    fun tabLabel(): String

    /**
     * Keeps the library of this source fresh for its tab and returns the signed-in account, or null before sign-in.
     * The tab calls it in its composition while it is shown, then builds its list with [libraryItems].
     */
    @Composable
    fun rememberLibraryAccount(): MusicProviderAccount?

    /**
     * Liked tracks, playlists and albums of this source: the whole content of its tab, as lazy items of the music
     * screen list. Cover grids give one item per row of [columns], so a large library keeps only the covers on screen.
     * Before sign-in ([account] null) it shows a card whose button calls [onSignIn]. [onPlay] starts a list at an
     * index; null means the rows cannot play yet. [onOpenCollection] opens a collection screen by its reference; null
     * means collections play on tap instead.
     */
    fun LazyListScope.libraryItems(
        account: MusicProviderAccount?,
        columns: Int,
        onPlay: ((List<ProviderTrack>, Int) -> Unit)?,
        onSignIn: () -> Unit,
        onOpenCollection: ((String) -> Unit)?,
        topInset: Dp = 0.dp,
    )

    /** True while the tab reloads its library from the service. */
    @Composable
    fun isRefreshing(): Boolean

    /** Reloads the library of the tab from the service, for the pull-to-refresh gesture. */
    fun refresh()

    /**
     * Full screen of one collection of this source: a playlist, an album or the whole liked list. [ref] is the string
     * [libraryItems] passed to its `onOpenCollection`; [onOpenCollection] opens another one, such as the album of a
     * track.
     */
    @Composable
    fun CollectionScreen(ref: String, onBack: () -> Unit, onOpenCollection: (String) -> Unit)

    /** Reference of the album screen of [albumId], for opening it from the player. */
    fun albumRef(albumId: String): String

    /** Reference of the artist page of [artistId], for opening it from a search result. */
    fun artistRef(artistId: String): String

    /** Reference of the full, paginated results of one search category: [query] and the source's type wire value. */
    fun searchRef(query: String, typeWire: String): String

    /** Reference of the screen of [playlist], for opening it from a link. */
    fun playlistRef(playlist: ProviderPlaylist): String
}

object ProviderMusicHosts {
    @Volatile
    private var yandexHost: ProviderMusicHost? = null

    @Volatile
    private var yandexLoaded = false

    /** Yandex Music host for the music screens, or null when this build does not include the source. */
    @Synchronized
    fun yandex(): ProviderMusicHost? {
        if (!yandexLoaded) {
            yandexLoaded = true
            yandexHost = YandexMusicHost()
        }
        return yandexHost
    }

    @Volatile
    private var soundCloudHost: ProviderMusicHost? = null

    @Volatile
    private var soundCloudLoaded = false

    /** SoundCloud host for the music screens. It works anonymously and is always present. */
    @Synchronized
    fun soundcloud(): ProviderMusicHost? {
        if (!soundCloudLoaded) {
            soundCloudLoaded = true
            soundCloudHost = SoundCloudMusicHost()
        }
        return soundCloudHost
    }

}
