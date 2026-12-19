package com.beykus.beygram.data.soundcloud

import android.content.Context
import com.beykus.beygram.data.music.provider.MusicProvider
import com.beykus.beygram.data.music.provider.MusicProviderAccount
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.MusicProviderState
import com.beykus.beygram.data.music.provider.ProviderAudio
import com.beykus.beygram.data.music.provider.ProviderLyrics
import com.beykus.beygram.data.music.provider.ProviderPlaylist
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.music.provider.ProviderSource
import com.beykus.beygram.data.music.provider.ProviderTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** Kind prefixes used in [ProviderPlaylist.kind] and [MusicProvider.playlistTracks] for SoundCloud. */
internal object SoundCloudKind {
    const val PLAYLIST = "playlist:"
    const val SYSTEM = "system:"
    const val USER = "user:"
    const val RELATED = "related:"

    fun forPlaylist(playlist: ScPlaylist): String =
        if (playlist.isSystem && !playlist.urn.isNullOrBlank()) SYSTEM + playlist.urn else PLAYLIST + playlist.id
}

/**
 * Public SoundCloud as a music source. No account is needed: the provider works anonymously with a public
 * `client_id`, so its state is always signed in as the SoundCloud catalog. Likes, own playlists and dislikes need an
 * account and stay unavailable, like other optional features the public API does not offer anonymously.
 */
internal class SoundCloudMusicProvider(
    private val api: SoundCloudApi,
    private val lyricsClient: SoundCloudLyricsClient = SoundCloudLyricsClient(),
) : MusicProvider {

    private val mutableState = MutableStateFlow<MusicProviderState>(
        MusicProviderState.SignedIn(ANONYMOUS_ACCOUNT)
    )
    override val state: StateFlow<MusicProviderState> = mutableState.asStateFlow()

    private val lyricsCache = object : LinkedHashMap<String, ProviderResult<ProviderLyrics>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ProviderResult<ProviderLyrics>>?): Boolean =
            size > LYRICS_CACHE_LIMIT
    }

    override suspend fun search(query: String, limit: Int): ProviderResult<List<ProviderTrack>> =
        withContext(Dispatchers.IO) {
            val text = query.trim()
            if (text.isEmpty()) return@withContext ProviderResult.Success(emptyList())
            api.searchTracks(text, limit.coerceIn(1, 50)).mapSoundCloud { it.playableTracks() }
        }

    /** Searches playlists too, for the search section of the host. */
    suspend fun searchAll(query: String, limit: Int = 20): ProviderResult<List<ProviderTrack>> = search(query, limit)

    /** Tracks that are trending on SoundCloud right now. */
    suspend fun trending(limit: Int = 30): ProviderResult<List<ProviderTrack>> = withContext(Dispatchers.IO) {
        api.trending(limit).mapSoundCloud { it.playableTracks() }
    }

    /** Curated playlists of the public discover page. */
    suspend fun discoverPlaylists(limit: Int = 12): ProviderResult<List<ProviderPlaylist>> = withContext(Dispatchers.IO) {
        api.mixedSelections().mapSoundCloud { all -> all.take(limit).map { it.toProviderPlaylist() } }
    }

    suspend fun related(trackId: String, limit: Int = 30): ProviderResult<List<ProviderTrack>> = withContext(Dispatchers.IO) {
        api.related(trackId, limit).mapSoundCloud { it.playableTracks() }
    }

    override suspend fun likedTracks(): ProviderResult<List<ProviderTrack>> =
        ProviderResult.Failure(MusicProviderFailure.NotSignedIn)

    override suspend fun tracks(ids: List<String>): ProviderResult<List<ProviderTrack>> = withContext(Dispatchers.IO) {
        api.tracks(ids).mapSoundCloud { tracks -> tracks.map { it.toProviderTrack() } }
    }

    override suspend fun setLiked(trackId: String, liked: Boolean): ProviderResult<Unit> =
        ProviderResult.Failure(MusicProviderFailure.NotSignedIn)

    override suspend fun playlists(): ProviderResult<List<ProviderPlaylist>> = discoverPlaylists()

    override suspend fun playlistTracks(kind: String, ownerUid: String?): ProviderResult<List<ProviderTrack>> =
        withContext(Dispatchers.IO) {
            if (kind.startsWith(SoundCloudKind.RELATED)) {
                api.related(kind.removePrefix(SoundCloudKind.RELATED), 30).mapSoundCloud { it.playableTracks() }
            } else collection(kind).mapSoundCloud { it.second }
        }

    /** Title of a collection together with its tracks, for the collection screen of the host. */
    suspend fun collection(kind: String): ProviderResult<Pair<String, List<ProviderTrack>>> = withContext(Dispatchers.IO) {
        when {
            kind.startsWith(SoundCloudKind.PLAYLIST) -> api.playlist(kind.removePrefix(SoundCloudKind.PLAYLIST))
                .thenSoundCloud { resolveDetails(it) }
            kind.startsWith(SoundCloudKind.SYSTEM) -> api.systemPlaylist(kind.removePrefix(SoundCloudKind.SYSTEM))
                .thenSoundCloud { resolveDetails(it) }
            kind.startsWith(SoundCloudKind.USER) -> {
                val uid = kind.removePrefix(SoundCloudKind.USER)
                api.userTracks(uid, 50).mapSoundCloud { "SoundCloud" to it.playableTracks() }
            }
            else -> ProviderResult.Failure(MusicProviderFailure.NotFound)
        }
    }

    private suspend fun resolveDetails(details: ScPlaylistDetails): ProviderResult<Pair<String, List<ProviderTrack>>> {
        val inline = details.entries.mapNotNull { it.track }.associateBy { it.id }
        val missingIds = details.entries.asSequence().map { it.id }.distinct()
            .filterNot(inline::containsKey).map(Long::toString).toList()
        return api.tracks(missingIds).mapSoundCloud { missing ->
            val fetched = missing.associateBy { it.id }
            val ordered = details.entries.mapNotNull { it.track ?: inline[it.id] ?: fetched[it.id] }
            details.playlist.title to ordered.playableTracks()
        }
    }

    override suspend fun lyrics(trackId: String): ProviderResult<ProviderLyrics> = withContext(Dispatchers.IO) {
        synchronized(lyricsCache) { lyricsCache[trackId] }?.let { return@withContext it }
        val result = api.track(trackId).thenSoundCloud { details -> lyricsClient.fetch(details.track) }
        // Only results that say something about the track itself are kept.
        if (result is ProviderResult.Success || (result is ProviderResult.Failure && result.failure == MusicProviderFailure.NotFound)) {
            synchronized(lyricsCache) { lyricsCache[trackId] = result }
        }
        result
    }

    override fun invalidateLyrics(trackId: String) {
        synchronized(lyricsCache) { lyricsCache.remove(trackId) }
    }

    override suspend fun audio(trackId: String): ProviderResult<ProviderAudio> = audio(trackId, {}, {})

    suspend fun audio(
        trackId: String,
        trackHttp: SoundCloudHttpTrace,
        streamHttp: SoundCloudHttpTrace,
    ): ProviderResult<ProviderAudio> = withContext(Dispatchers.IO) {
        api.track(trackId, trackHttp).thenSoundCloud { api.streamUrl(it, streamHttp) }
    }

    /** Internal cache size, for tests. */
    internal fun lyricsCacheSize(): Int = synchronized(lyricsCache) { lyricsCache.size }

    companion object {
        private const val LYRICS_CACHE_LIMIT = 64
        val ANONYMOUS_ACCOUNT = MusicProviderAccount(uid = "soundcloud:public", displayName = "SoundCloud", hasSubscription = true)
    }
}

private fun List<ScTrack>.playableTracks(): List<ProviderTrack> =
    asSequence().filter { it.allowed }.distinctBy { it.id }.map { it.toProviderTrack() }.toList()

private inline fun <T, R> ProviderResult<T>.mapSoundCloud(map: (T) -> R): ProviderResult<R> =
    thenSoundCloud { ProviderResult.Success(map(it)) }

private inline fun <T, R> ProviderResult<T>.thenSoundCloud(map: (T) -> ProviderResult<R>): ProviderResult<R> =
    when (this) {
        is ProviderResult.Failure -> this
        is ProviderResult.Success -> map(value)
    }

/** Provider factory of SoundCloud: available in every build, no configuration or sign-in keys are needed. */
internal class SoundCloudMusicProviderFactory : com.beykus.beygram.data.music.provider.MusicProviderFactory {
    override fun create(appContext: Context): MusicProvider = SoundCloudMusicProvider(
        api = SoundCloudApi(SoundCloudClientIdStore(appContext)),
    )
}

internal fun ScTrack.toProviderTrack(): ProviderTrack = ProviderTrack(
    trackId = id.toString(),
    title = title,
    artists = listOf(artist),
    albumTitle = albumTitle,
    durationMs = durationMs,
    coverUrl = artworkUrl,
    isAvailable = allowed,
    liked = null,
    albumId = null,
    artistRefs = artistId?.takeIf { it.isNotBlank() }?.let { listOf(com.beykus.beygram.data.music.provider.ProviderArtistRef(it, artist)) }.orEmpty(),
    source = ProviderSource.SoundCloud,
    shareUrl = permalinkUrl,
)

internal fun ScPlaylist.toProviderPlaylist(): ProviderPlaylist = ProviderPlaylist(
    kind = SoundCloudKind.forPlaylist(this),
    title = title,
    trackCount = trackCount,
    coverUrl = artworkUrl,
    isOwn = false,
    ownerUid = null,
    ownerName = ownerName,
    uuid = null,
)
