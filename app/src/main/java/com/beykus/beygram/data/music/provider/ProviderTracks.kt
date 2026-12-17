package com.beykus.beygram.data.music.provider

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.playback.PlaybackEngine
import com.beykus.beygram.playback.PlaybackItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * Source tracks the app has shown or queued, by player key, and the actions on them that do not need their screen:
 * play next, like, open the album and share a link. The player menu reads a track from here, because a queue row
 * holds only its key.
 *
 * Sharing a source track sends only a link to its page on the service, as text. The audio file is never forwarded,
 * exported or put on a profile.
 */
object ProviderTracks {
    private const val MAX_REMEMBERED = 5_000
    private const val YANDEX_MUSIC_WEB = "https://music.yandex.ru"

    private val tracks = LinkedHashMap<String, ProviderTrack>()
    private val tempoPriors = ProviderTempoPriorCache(MAX_REMEMBERED)

    private val _liked = MutableStateFlow<Map<String, Boolean>>(emptyMap())

    /** What the app knows about likes, by track id. A track missing here has an unknown like. */
    val liked: StateFlow<Map<String, Boolean>> = _liked.asStateFlow()

    /**
     * Caches [list]. [startedAt] is the [likeRevision] read before the list was requested: a like changed after it keeps
     * its state, so a load that finishes late cannot put back a like the user has just removed (or the reverse).
     */
    fun remember(list: List<ProviderTrack>, startedAt: Long? = null) {
        synchronized(tracks) {
            if (tracks.size > MAX_REMEMBERED) tracks.clear()
            list.forEach {
                tempoPriors.remember(it)
                tracks[it.key] = it
            }
        }
        val known = list.mapNotNull { track -> track.liked?.let { track.trackId to it } }
        if (known.isEmpty()) return
        synchronized(likeLock) {
            val current = known.filter { (id, _) -> startedAt == null || (likeChangedAt[id] ?: 0L) <= startedAt }
            if (current.isNotEmpty()) _liked.update { it + current }
        }
    }

    private val likeLock = Any()
    private var likeRevision = 0L
    private val likeChangedAt = HashMap<String, Long>()

    /** The revision of the latest like change; read it before a request whose likes must not overwrite newer changes. */
    fun likeRevision(): Long = synchronized(likeLock) { likeRevision }

    /** Sets the known like of [trackId] (null forgets it) and records the change for [remember]. */
    private fun changeLikeState(trackId: String, value: Boolean?) = synchronized(likeLock) {
        likeRevision += 1
        likeChangedAt[trackId] = likeRevision
        _liked.update { if (value == null) it - trackId else it + (trackId to value) }
    }

    /** The source track behind a player key, if the app has seen it. */
    fun byKey(key: String): ProviderTrack? = synchronized(tracks) { tracks[key] }

    /** Rotor tempo prior for the original provider track, retained across metadata-sparse catalog refreshes. */
    fun tempoPriorByKey(key: String): Double? = tempoPriors.byKey(key)

    /** Whether [key] is a track of a source rather than a Telegram file. */
    fun isProviderKey(key: String): Boolean = ProviderSource.forKey(key) != null

    /** Address of the track's page on the service. It opens in the service's app or site. */
    fun webLink(track: ProviderTrack): String = when (track.source) {
        ProviderSource.SoundCloud -> track.shareUrl?.takeIf { it.isNotBlank() }
            ?: "https://soundcloud.com/tracks/${track.trackId}"
        ProviderSource.Yandex -> if (track.albumId.isNullOrBlank()) {
            "$YANDEX_MUSIC_WEB/track/${track.trackId}"
        } else {
            "$YANDEX_MUSIC_WEB/album/${track.albumId}/track/${track.trackId}"
        }
    }

    /** Opens the system share sheet with the track name and its link; Telegram chats are among the targets. */
    fun shareLink(context: Context, track: ProviderTrack, chooserTitle: String) {
        val name = listOf(track.performer, track.title).filter { it.isNotBlank() }.joinToString(" — ")
        shareText(context, if (name.isBlank()) webLink(track) else "$name\n${webLink(track)}", chooserTitle)
    }

    /** Address of an album's page on the service. It opens in the service's app or site. */
    fun albumWebLink(albumId: String): String = "$YANDEX_MUSIC_WEB/album/$albumId"

    /** Opens the system share sheet with the album name and its link. */
    fun shareAlbumLink(context: Context, title: String, albumId: String, chooserTitle: String) {
        val link = albumWebLink(albumId)
        shareText(context, if (title.isBlank()) link else "$title\n$link", chooserTitle)
    }

    /** Address of a playlist's page on the service. It opens in the service's app or site. */
    fun playlistWebLink(uuid: String): String = "$YANDEX_MUSIC_WEB/playlists/$uuid"

    /** Opens the system share sheet with the playlist name and its link. */
    fun sharePlaylistLink(context: Context, title: String, uuid: String, chooserTitle: String) {
        val link = playlistWebLink(uuid)
        shareText(context, if (title.isBlank()) link else "$title\n$link", chooserTitle)
    }

    /** Shares only the caller's frozen, public text. A cancelled chooser does not imply delivery. */
    fun sharePublicText(context: Context, text: String, chooserTitle: String): Boolean = try {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(send, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    private fun shareText(context: Context, text: String, chooserTitle: String) {
        sharePublicText(context, text, chooserTitle)
    }

    /**
     * Marks the ids of the account's whole liked list as liked, so a track seen first in an album or playlist shows
     * its real state. Ids already known keep their state.
     */
    fun rememberLikedIds(ids: Collection<String>) {
        _liked.update { known -> ids.associateWith { true } + known }
        _likedListKnown.value = true
    }

    private val _likedListKnown = MutableStateFlow(false)

    /** True once the whole liked list of the account was read: a track missing from it is then not liked. */
    val likedListKnown: StateFlow<Boolean> = _likedListKnown.asStateFlow()

    /** Forgets every like, for example after sign-out. */
    fun clearLikes() {
        _likedListKnown.value = false
        _liked.value = emptyMap()
    }

    /** Process-wide, so a like outlives the menu or screen that asked for it. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** [setLiked] on the process scope; [onFailure] runs on the main thread when the service refused it. */
    fun setLikedInBackground(context: Context, track: ProviderTrack, liked: Boolean, onFailure: () -> Unit) {
        val app = context.applicationContext
        scope.launch {
            if (setLiked(app, track, liked) is ProviderResult.Failure) onFailure()
        }
    }

    /** Likes or unlikes [track] in the service library. The local state changes at once and returns on failure. */
    suspend fun setLiked(context: Context, track: ProviderTrack, liked: Boolean): ProviderResult<Unit> {
        // Only the account-backed source keeps likes. SoundCloud works anonymously and has no liked list.
        if (track.source != ProviderSource.Yandex) return ProviderResult.Failure(MusicProviderFailure.Unavailable)
        val provider = MusicProviders.yandex(context) ?: return ProviderResult.Failure(MusicProviderFailure.Unavailable)
        val before = _liked.value[track.trackId]
        changeLikeState(track.trackId, liked)
        val result = try {
            withContext(Dispatchers.IO) { provider.setLiked(track.trackId, liked) }
        } catch (e: CancellationException) {
            // Not known whether the service saved it: the state goes back to what it was before.
            changeLikeState(track.trackId, before)
            throw e
        }
        if (result is ProviderResult.Failure) {
            changeLikeState(track.trackId, before)
        }
        return result
    }

    /** The queue row of [track], as the player builds it for a source queue. */
    fun playbackItem(track: ProviderTrack): PlaybackItem = PlaybackItem(
        key = track.key,
        kind = MediaKind.Audio,
        path = "",
        title = track.title,
        durationSeconds = (track.durationMs / 1_000L).toInt(),
        performer = track.performer,
        trackTitle = track.title,
        album = track.albumTitle.orEmpty(),
    )

    /** Puts [track] right after the current track, or starts it when nothing plays. */
    private const val UNDO_WINDOW_MS = 5_000L

    private val _pendingDislike = MutableStateFlow<ProviderTrack?>(null)

    /** The track just skipped as disliked while its undo offer shows; null when there is none. */
    val pendingDislike: StateFlow<ProviderTrack?> = _pendingDislike.asStateFlow()
    private var undoJob: Job? = null

    /**
     * Skips [track] at once and sends its dislike after [UNDO_WINDOW_MS]. [undoDislike] within that time puts the track
     * back next in the queue and sends nothing. An earlier dislike still on its way is not cancelled. A failed request is
     * dropped: it only tunes the source, playback goes on.
     */
    fun dislikeWithUndo(context: Context, track: ProviderTrack) {
        val app = context.applicationContext
        PlaybackEngine.next()
        _pendingDislike.value = track
        undoJob = scope.launch {
            delay(UNDO_WINDOW_MS)
            if (_pendingDislike.value?.trackId == track.trackId) _pendingDislike.value = null
            if (ProviderSource.forKey(track.key) == ProviderSource.Yandex) {
                withContext(Dispatchers.IO) { MusicProviders.yandex(app)?.setDisliked(track.trackId, true, track.albumId) }
            }
        }
    }

    /** Puts the disliked track back next in the queue and cancels its dislike, if the undo window is still open. */
    fun undoDislike(context: Context) {
        val track = _pendingDislike.value ?: return
        undoJob?.cancel()
        undoJob = null
        _pendingDislike.value = null
        playNext(context, track)
    }

    fun playNext(context: Context, track: ProviderTrack) {
        if (!track.isAvailable) return
        remember(listOf(track))
        ProviderArtwork.watch(context)
        PlaybackEngine.enqueue(context, playbackItem(track), source = null, atEnd = false)
    }
}
