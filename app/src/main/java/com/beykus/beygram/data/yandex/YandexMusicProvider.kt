package com.beykus.beygram.data.yandex

import android.util.Log
import com.beykus.beygram.data.music.provider.MusicProvider
import com.beykus.beygram.data.music.provider.MusicProviderAccount
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.MusicProviderState
import com.beykus.beygram.data.music.provider.ProviderAlbum
import com.beykus.beygram.data.music.provider.ProviderAlbumTracks
import com.beykus.beygram.data.music.provider.ProviderAudio
import com.beykus.beygram.data.music.provider.ProviderLyrics
import com.beykus.beygram.data.music.provider.ProviderPlaylist
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.music.provider.ProviderSpecialAudio
import com.beykus.beygram.data.music.provider.ProviderTrack
import com.beykus.beygram.data.music.provider.ProviderTrailer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/** Result of one sign-in poll. The UI repeats polls at the interval until [Signed] or [Failed]. */
internal sealed interface YandexSignInPoll {
    object Pending : YandexSignInPoll
    object SlowDown : YandexSignInPoll
    data class Signed(val account: MusicProviderAccount) : YandexSignInPoll
    data class Failed(val failure: MusicProviderFailure) : YandexSignInPoll
}

/**
 * Yandex Music source for the DEV build. Sign-in and sign-out are methods of this class (not of [MusicProvider]),
 * because only the DEV settings screen uses them.
 */
internal class YandexMusicProvider(
    private val store: YandexSessionStorage,
    private val http: YandexHttp,
    private val api: YandexApi,
    private val auth: YandexAuth,
    private val now: () -> Long = { System.currentTimeMillis() },
    /** Deletes what the app keeps about the account besides the session, such as the library snapshot. */
    private val onSignedOut: () -> Unit = {},
    /** False when the OAuth pair is missing. A seam for tests, where the build config is blank. */
    private val isConfigured: () -> Boolean = { YandexConfig.isConfigured },
) : MusicProvider {

    private val mutableState = MutableStateFlow<MusicProviderState>(MusicProviderState.SignedOut)
    override val state: StateFlow<MusicProviderState> = mutableState.asStateFlow()

    private val refreshLock = java.util.concurrent.locks.ReentrantLock()

    /**
     * Identifies the signed-in account. Bumped, under [refreshLock], whenever the account is replaced or removed:
     * a sign-in commit, a sign-out, a refused refresh token. Not bumped by a plain token refresh. A request remembers
     * the value it started with, and its result is dropped if the value changed, so it can never act on another account.
     */
    @Volatile
    private var generation = 0L

    /**
     * The signed-in account and its generation, published together with [state] after every change, so a reader
     * never pairs one account's uid with another sign-in's generation.
     */
    @Volatile
    private var identity: YandexAccountIdentity? = null

    init {
        publish(store.load()?.let { MusicProviderState.SignedIn(it.toAccount()) } ?: MusicProviderState.SignedOut)
    }

    /** Publishes [value] and the matching identity. Under [refreshLock] wherever the account can change. */
    private fun publish(value: MusicProviderState) {
        identity = (value as? MusicProviderState.SignedIn)?.let { YandexAccountIdentity(it.account.uid, generation) }
        mutableState.value = value
    }

    /** The account signed in now with its generation, or null when signed out. Lock-free snapshot, like [accountGeneration]. */
    fun accountIdentity(): YandexAccountIdentity? = identity

    /**
     * The generation of the account signed in now, or null when signed out. A lock-free snapshot, safe on the main
     * thread (a token refresh holds [refreshLock] during its request). It lets a caller bind work to one sign-in; the
     * authoritative check is the one `withSessionGen` makes under the lock when it captures the session.
     */
    fun accountGeneration(): Long? = identity?.generation

    /** Moves to the next account generation and forgets what was cached for the previous one. Call under [refreshLock]. */
    private fun bumpGeneration() {
        generation += 1
        canvasDiagnostics = null
        waveCatalogCache.clear()
        historyCache.clear()
        synchronized(collectionLock) {
            collectionBlockCache.clear()
            collectionRequests.clear()
        }
        synchronized(wheelLock) { wheelCache.clear() }
        trackDetailsCache.clear()
        synchronized(lyricsLock) {
            lyricsCache.clear()
            lyricsInFlight.clear()
            lyricsEpoch += 1
        }
    }

    // Sign-in -----------------------------------------------------------------------------------------------------

    /** A code that was requested but not yet confirmed, with the time it stops being valid. */
    data class PendingSignIn(val code: YandexDeviceCode, val deadlineMs: Long)

    /**
     * Guards [pending]. Separate from [refreshLock], which is held during token refresh requests, so the screen can
     * cancel an attempt from the main thread without waiting for the network. Order: [refreshLock], then this one.
     */
    private val pendingLock = Any()

    /** The current sign-in attempt. Written under [pendingLock]; a poll of any other code is stale. */
    @Volatile
    private var pending: PendingSignIn? = null

    /** The pending code, if any. Kept here so a recreated screen can resume polling. */
    fun pendingSignIn(): PendingSignIn? = pending?.takeIf { now() < it.deadlineMs }

    /** Drops the pending attempt, so a poll still in flight for it cannot sign anyone in. */
    fun clearPendingSignIn() {
        synchronized(pendingLock) {
            attemptId += 1
            pending = null
        }
    }

    /**
     * Numbers the sign-in attempts. Written under [pendingLock]. An attempt reserves a number before it asks for a
     * device code; cancelling, signing out or starting another attempt bumps it, so a late code is never published.
     */
    private var attemptId = 0L

    /** True while [code] is the current attempt and has not expired. Call under [pendingLock]. */
    private fun isCurrentAttempt(code: YandexDeviceCode): Boolean {
        val current = pending ?: return false
        return current.code.deviceCode == code.deviceCode && now() < current.deadlineMs
    }

    suspend fun startSignIn(): ProviderResult<YandexDeviceCode> = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext ProviderResult.Failure(MusicProviderFailure.Unavailable)
        // Reserve the attempt before the request: a cancel or a newer attempt during it makes this one stale.
        val attempt = synchronized(pendingLock) {
            attemptId += 1
            attemptId
        }
        when (val result = auth.requestDeviceCode(deviceId = store.deviceId())) {
            is ProviderResult.Failure -> result
            is ProviderResult.Success -> {
                // A cancelled screen does not interrupt the blocking request above, so check again here.
                ensureActive()
                // A new attempt replaces the old one, so polls of the old code become stale.
                val published = synchronized(pendingLock) {
                    if (attemptId == attempt) {
                        pending = PendingSignIn(result.value, now() + result.value.expiresInSec * 1_000L)
                        true
                    } else {
                        false
                    }
                }
                if (published) result else ProviderResult.Failure(MusicProviderFailure.NotSignedIn)
            }
        }
    }

    suspend fun pollSignIn(code: YandexDeviceCode): YandexSignInPoll = withContext(Dispatchers.IO) {
        val stale = YandexSignInPoll.Failed(MusicProviderFailure.NotSignedIn)
        // Cheap early exit: no request for an attempt that was cancelled, replaced or has expired.
        if (!synchronized(pendingLock) { isCurrentAttempt(code) }) return@withContext stale
        when (val outcome = auth.pollToken(code.deviceCode)) {
            YandexPollOutcome.Pending -> YandexSignInPoll.Pending
            YandexPollOutcome.SlowDown -> YandexSignInPoll.SlowDown
            is YandexPollOutcome.Failed -> {
                val wasCurrent = synchronized(pendingLock) {
                    val current = pending?.code?.deviceCode == code.deviceCode
                    if (current) pending = null
                    current
                }
                if (wasCurrent) YandexSignInPoll.Failed(outcome.failure) else stale
            }
            is YandexPollOutcome.Tokens -> {
                val tokens = outcome.tokens
                when (val account = api.account(tokens.accessToken)) {
                    is ProviderResult.Failure -> YandexSignInPoll.Failed(account.failure)
                    is ProviderResult.Success -> {
                        val session = YandexSession(
                            accessToken = tokens.accessToken,
                            refreshToken = tokens.refreshToken,
                            expiresAtMs = tokens.expiresAtMs,
                            uid = account.value.uid,
                            displayName = account.value.displayName,
                            hasSubscription = account.value.hasPlus,
                        )
                        // A cancelled screen does not interrupt the blocking requests above, so check again here.
                        ensureActive()
                        val committed = refreshLock.withLyricsCancellation {
                            val current = synchronized(pendingLock) {
                                isCurrentAttempt(code).also {
                                    if (it) {
                                        pending = null
                                        // A code request still in flight must not leave a new code pending after sign-in.
                                        attemptId += 1
                                    }
                                }
                            }
                            if (current) {
                                store.save(session)
                                bumpGeneration()
                                val signedIn = session.toAccount()
                                publish(MusicProviderState.SignedIn(signedIn))
                                signedIn
                            } else {
                                null
                            }
                        }
                        if (committed == null) {
                            stale
                        } else {
                            logSubscription(account.value)
                            YandexSignInPoll.Signed(committed)
                        }
                    }
                }
            }
        }
    }

    /** Last subscription status seen from the service, for the on-screen diagnostics row. No tokens or names. */
    @Volatile
    var subscriptionDiagnostics: String? = null
        private set

    /** Last failed lyrics request, redacted, for the diagnostics row. No tokens, links, lyrics or track ids. */
    @Volatile
    var lyricsDiagnostics: String? = null
        private set

    /** Last redacted track canvas/video field summary seen from API responses. No URLs, tokens or track ids. */
    @Volatile
    var canvasDiagnostics: String? = null
        private set

    internal fun recordCanvasDiagnostics(summary: String) {
        canvasDiagnostics = summary
    }

    /** DEV diagnostics: the flag the app derived and the key names the service sent. No tokens or names. */
    private fun logSubscription(account: YandexAccount) {
        val line = "hasPlus=${account.hasPlus}; ${account.plusSummary}"
        // The log is only a convenience; it must never break sign-in, and it is not available in plain unit tests.
        runCatching { Log.i(TAG_SUBSCRIPTION, line) }
        subscriptionDiagnostics = line
    }

    /** Removes the session from this device. The token is not revoked on the service side. */
    suspend fun signOut() = withContext(Dispatchers.IO) {
        clearSession()
    }

    /** Deletes the stored session and publishes SignedOut. Under the lock, so a refresh cannot write it back. */
    private fun clearSession() {
        refreshLock.withLyricsCancellation {
            synchronized(pendingLock) {
                attemptId += 1
                pending = null
            }
            store.clear()
            bumpGeneration()
            publish(MusicProviderState.SignedOut)
        }
        runCatching { onSignedOut() }
    }

    /**
     * Deletes the stored session only if it is still the one of generation [gen]. A late failure of a request that
     * belonged to a previous account must not delete the account that signed in since. True when it cleared.
     */
    private fun clearSessionIf(gen: Long): Boolean {
        val cleared = refreshLock.withLyricsCancellation {
            if (generation != gen) {
                false
            } else {
                store.clear()
                bumpGeneration()
                publish(MusicProviderState.SignedOut)
                true
            }
        }
        if (cleared) runCatching { onSignedOut() }
        return cleared
    }

    /** Reloads uid, name and subscription from the service, for the account card. */
    suspend fun refreshAccount(): ProviderResult<MusicProviderAccount> = withSessionGen { session, gen ->
        when (val account = api.account(session.accessToken)) {
            is ProviderResult.Failure -> account
            is ProviderResult.Success -> {
                logSubscription(account.value)
                // Write back only if the account is still the one this request started with: a sign-out (or a
                // sign-in with another account) during the request must not be undone. The stored session is used
                // as the base, so a token refreshed meanwhile in the same generation is kept.
                val saved = refreshLock.withLyricsCancellation {
                    val current = store.load()
                    if (generation == gen && current != null) {
                        val updated = current.copy(
                            uid = account.value.uid,
                            displayName = account.value.displayName,
                            hasSubscription = account.value.hasPlus,
                        )
                        store.save(updated)
                        publish(MusicProviderState.SignedIn(updated.toAccount()))
                        updated.toAccount()
                    } else {
                        null
                    }
                }
                if (saved != null) ProviderResult.Success(saved)
                else ProviderResult.Failure(MusicProviderFailure.NotSignedIn)
            }
        }
    }

    // MusicProvider -----------------------------------------------------------------------------------------------

    override suspend fun search(query: String, limit: Int): ProviderResult<List<ProviderTrack>> =
        withSession { s -> api.search(s.accessToken, query, limit) }

    /** Tracks and sections for [query] in one search (DEV). Read-only; the account comes from the session. */
    suspend fun searchAll(query: String, trackLimit: Int, sectionLimit: Int): ProviderResult<YandexSearchAll> =
        withSession { s -> api.searchAll(s.accessToken, s.uid, query, trackLimit, sectionLimit) }

    /** An artist's discography list, newest first (DEV). [path] selects studio/compilation/all. Read-only. */
    suspend fun artistAlbums(artistId: String, limit: Int, path: String = "direct-albums"): ProviderResult<List<ProviderAlbum>> =
        withSession { s -> api.artistAlbums(s.accessToken, artistId, limit, path) }

    /** One page of a single-type search for the category list (DEV). Read-only; the account comes from the session. */
    suspend fun searchCategory(query: String, type: YandexSearchType, page: Int, limit: Int): ProviderResult<YandexSearchPage> =
        withSession { s -> api.searchPage(s.accessToken, s.uid, query, type, page, limit) }

    /** Tracks of this artist the account already knows (DEV). Read-only; the account comes from the session. */
    suspend fun artistFamiliar(artistId: String, limit: Int): ProviderResult<List<ProviderTrack>> =
        withSession { s -> api.artistFamiliar(s.accessToken, artistId, limit) }

    /** Tracks similar to [trackId] (DEV). Read-only; the account comes from the session. */
    suspend fun similarTracks(trackId: String, limit: Int): ProviderResult<List<ProviderTrack>> =
        withSession { s -> api.similarTracks(s.accessToken, trackId, limit) }

    /** A landing page skeleton (DEV): its title and blocks. Read-only; the account comes from the session. */
    suspend fun landingSkeleton(landingId: String, limit: Int): ProviderResult<YandexLandingSkeleton> =
        withSession { s -> api.landingSkeleton(s.accessToken, landingId, limit) }

    private val collectionLock = Any()
    private data class CollectionPageKey(val uid: String, val sourceUri: String, val page: Int, val pageSize: Int)
    private data class CollectionRequestKey(val page: CollectionPageKey, val generation: Long)

    private val collectionBlockCache = object : LinkedHashMap<CollectionPageKey, YandexCollectionBlock>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<CollectionPageKey, YandexCollectionBlock>?): Boolean =
            size > 32
    }

    private val collectionRequestScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val collectionRequests = mutableMapOf<CollectionRequestKey, Deferred<ProviderResult<YandexCollectionBlock>>>()

    /** One page of a collection block by its source uri (DEV), cached per account and cleared on generation bump. */
    suspend fun collectionEntities(sourceUri: String, page: Int, pageSize: Int): ProviderResult<YandexCollectionBlock> =
        withSessionGen { s, gen ->
            val cacheKey = CollectionPageKey(s.uid, sourceUri, page, pageSize)
            synchronized(collectionLock) { collectionBlockCache[cacheKey] }?.let {
                return@withSessionGen ProviderResult.Success(it)
            }
            val requestKey = CollectionRequestKey(cacheKey, gen)
            val request = synchronized(collectionLock) {
                collectionBlockCache[cacheKey]?.let { return@withSessionGen ProviderResult.Success(it) }
                collectionRequests[requestKey] ?: collectionRequestScope.async(start = CoroutineStart.LAZY) {
                    val result = api.collectionEntities(s.accessToken, s.uid, sourceUri, page, pageSize)
                    if (result is ProviderResult.Success) {
                        // Use the same lock order as account-generation changes so stale work cannot repopulate cache.
                        refreshLock.withLyricsCancellation {
                            if (generation == gen) synchronized(collectionLock) { collectionBlockCache[cacheKey] = result.value }
                        }
                    }
                    result
                }.also { created ->
                    collectionRequests[requestKey] = created
                    created.invokeOnCompletion {
                        synchronized(collectionLock) {
                            if (collectionRequests[requestKey] === created) collectionRequests.remove(requestKey)
                        }
                    }
                }
            }
            request.start()
            request.await()
        }

    private val wheelLock = Any()
    private val wheelCache = object : LinkedHashMap<String, YandexWheel>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, YandexWheel>?): Boolean = size > 8
    }

    /** The wheel for the given wave seeds (DEV), cached per account and cleared on generation bump. */
    suspend fun wheel(seeds: List<String>): ProviderResult<YandexWheel> = withSessionGen { s, _ ->
        val key = "${s.uid}|${seeds.joinToString(",")}"
        synchronized(wheelLock) { wheelCache[key] }?.let { return@withSessionGen ProviderResult.Success(it) }
        when (val res = api.wheel(s.accessToken, seeds)) {
            is ProviderResult.Failure -> res
            is ProviderResult.Success -> {
                synchronized(wheelLock) { wheelCache[key] = res.value }
                res
            }
        }
    }

    suspend fun wheelFeedback(
        wheelId: String,
        eventType: String,
        itemType: String,
        itemId: String,
        position: Int,
    ): ProviderResult<Unit> = withSessionGen { s, _ ->
        api.wheelFeedback(s.accessToken, wheelId, eventType, itemType, itemId, position)
    }

    suspend fun listeningHistory(force: Boolean = false): ProviderResult<List<YandexHistoryDay>> =
        withSessionGen { s, _ ->
            if (!force) {
                historyCache.get(s.uid)?.let { return@withSessionGen ProviderResult.Success(it) }
            }
            when (val result = api.listeningHistory(s.accessToken)) {
                is ProviderResult.Failure -> result
                is ProviderResult.Success -> {
                    historyCache.put(s.uid, result.value)
                    result
                }
            }
        }

    /** DEV debug: one `/plays` request, returning its status and redacted body. Null result means the network failed. */
    suspend fun playsReport(events: List<YandexPlayEvent>, clientNowMs: Long, deviceHeader: String): ProviderResult<YandexPlaysReport?> =
        withSession { s -> ProviderResult.Success(api.playsReport(s.accessToken, events, clientNowMs, deviceHeader)) }

    /** One artist's page for the artist screen (DEV). Read-only; the answer is read defensively. */
    suspend fun artistPage(artistId: String, limit: Int): ProviderResult<YandexArtistPage> =
        withSession { s -> api.artistPage(s.accessToken, artistId, limit) }

    override suspend fun likedTracks(): ProviderResult<List<ProviderTrack>> = withSession { s ->
        when (val ids = api.likedTrackIds(s.accessToken, s.uid)) {
            is ProviderResult.Failure -> ids
            is ProviderResult.Success -> api.tracksByIds(s.accessToken, ids.value).map { tracks ->
                tracks.map { it.copy(liked = true) }
            }
        }
    }

    override suspend fun setLiked(trackId: String, liked: Boolean): ProviderResult<Unit> =
        withSession { s -> api.setLiked(s.accessToken, s.uid, trackId, liked) }

    override suspend fun setDisliked(trackId: String, disliked: Boolean, albumId: String?): ProviderResult<Unit> =
        withSession { s -> api.setDisliked(s.accessToken, s.uid, trackId, disliked, albumId) }

    /** Likes or unlikes an album, artist or playlist on the account (DEV). The id is the collection's own id. */
    suspend fun setCollectionLiked(kind: YandexLikeKind, id: String, liked: Boolean): ProviderResult<Unit> =
        withSessionGen { s, _ -> api.setLikedCollection(s.accessToken, s.uid, kind, id, liked) }

    suspend fun dislikedTrackIds(): ProviderResult<List<String>> =
        withSessionGen { s, _ -> api.dislikedTrackIds(s.accessToken, s.uid) }

    suspend fun setArtistDisliked(artistId: String, disliked: Boolean): ProviderResult<Unit> =
        withSessionGen { s, _ -> api.setArtistDisliked(s.accessToken, s.uid, artistId, disliked) }

    suspend fun createPlaylist(title: String, visibility: String = "private", description: String? = null): ProviderResult<YandexPlaylistHeader> =
        withSessionGen { s, _ -> api.createPlaylist(s.accessToken, s.uid, title, visibility, description) }

    suspend fun renamePlaylist(kind: String, name: String): ProviderResult<YandexPlaylistHeader> =
        withSessionGen { s, _ -> api.renamePlaylist(s.accessToken, s.uid, kind, name) }

    suspend fun setPlaylistDescription(kind: String, description: String): ProviderResult<YandexPlaylistHeader> =
        withSessionGen { s, _ -> api.setPlaylistDescription(s.accessToken, s.uid, kind, description) }

    suspend fun setPlaylistVisibility(kind: String, visibility: String): ProviderResult<YandexPlaylistHeader> =
        withSessionGen { s, _ -> api.setPlaylistVisibility(s.accessToken, s.uid, kind, visibility) }

    suspend fun deletePlaylist(kind: String): ProviderResult<Unit> =
        withSessionGen { s, _ -> api.deletePlaylist(s.accessToken, s.uid, kind) }

    suspend fun addTrackToPlaylist(kind: String, track: YandexPlaylistTrack): YandexChangeOutcome {
        val headerResult = withSessionGen { s, _ -> api.playlistHeader(s.accessToken, s.uid, kind) }
        val header = when (headerResult) {
            is ProviderResult.Failure -> return YandexChangeOutcome.Failed(headerResult.failure)
            is ProviderResult.Success -> headerResult.value
        }
        val op = playlistInsertOp(at = header.trackCount.coerceAtLeast(0), tracks = listOf(track))
        var outcome: YandexChangeOutcome = YandexChangeOutcome.Failed(MusicProviderFailure.NotSignedIn)
        withSessionGen { s, _ ->
            outcome = api.changePlaylist(s.accessToken, s.uid, kind, header.revision, listOf(op))
            ProviderResult.Success(Unit)
        }
        return outcome
    }

    suspend fun removeTrackFromPlaylist(kind: String, trackId: String, expectedIndex: Int): YandexChangeOutcome {
        val headerResult = withSessionGen { s, _ -> api.playlistHeader(s.accessToken, s.uid, kind) }
        val header = when (headerResult) {
            is ProviderResult.Failure -> return YandexChangeOutcome.Failed(headerResult.failure)
            is ProviderResult.Success -> headerResult.value
        }
        if (expectedIndex !in header.trackIds.indices || header.trackIds[expectedIndex] != trackId) {
            return YandexChangeOutcome.RevisionConflict
        }
        val op = playlistDeleteOp(from = expectedIndex, to = expectedIndex + 1)
        var outcome: YandexChangeOutcome = YandexChangeOutcome.Failed(MusicProviderFailure.NotSignedIn)
        withSessionGen { s, _ ->
            outcome = api.changePlaylist(s.accessToken, s.uid, kind, header.revision, listOf(op))
            ProviderResult.Success(Unit)
        }
        return outcome
    }

    override suspend fun playlists(): ProviderResult<List<ProviderPlaylist>> =
        withSession { s -> api.playlists(s.accessToken, s.uid) }

    override suspend fun playlistTracks(kind: String, ownerUid: String?): ProviderResult<List<ProviderTrack>> =
        withSession { s -> api.playlistTracks(s.accessToken, ownerUid ?: s.uid, kind) }

    override suspend fun likedTrackIds(): ProviderResult<List<String>> =
        withSession { s -> api.likedTrackIds(s.accessToken, s.uid) }

    override suspend fun tracks(ids: List<String>): ProviderResult<List<ProviderTrack>> =
        if (ids.isEmpty()) ProviderResult.Success(emptyList()) else withSession { s -> api.tracksByIds(s.accessToken, ids) }

    override suspend fun likedPlaylists(): ProviderResult<List<ProviderPlaylist>> =
        withSession { s -> api.likedPlaylists(s.accessToken, s.uid) }

    /**
     * Looks the playlist up by its web uuid. A direct `GET /playlist/{uuid}` opens any public playlist, including ones
     * the account neither owns nor follows. When that refuses (or for the `lk.` form), it falls back to the playlists
     * the service lists for the account: its own, then the ones it follows. The uuid the service reports must equal the
     * link's, so no other playlist opens by mistake.
     */
    override suspend fun playlistByUuid(uuid: String): ProviderResult<ProviderPlaylist> {
        val wanted = uuid.trim().lowercase()
        val direct = withSession { s -> api.playlistByUuid(s.accessToken, s.uid, wanted) }
        if (direct is ProviderResult.Success) return direct
        val own = playlists()
        if (own is ProviderResult.Success) {
            own.value.firstOrNull { it.hasUuid(wanted) }?.let { return ProviderResult.Success(it) }
        }
        val liked = likedPlaylists()
        if (liked is ProviderResult.Success) {
            liked.value.firstOrNull { it.hasUuid(wanted) }?.let { return ProviderResult.Success(it) }
        }
        return ProviderResult.Failure(MusicProviderFailure.NotFound)
    }

    /**
     * A playlist by its owner's login and kind, the form web share links use (DEV). Read-only. A refusal is returned as
     * a failure so the caller can open the link in the browser instead.
     */
    override suspend fun playlistByOwner(owner: String, kind: String): ProviderResult<ProviderPlaylist> =
        withSession { s -> api.playlistByOwner(s.accessToken, s.uid, owner, kind) }

    private fun ProviderPlaylist.hasUuid(wanted: String): Boolean = uuid?.trim()?.lowercase() == wanted

    override suspend fun likedAlbums(): ProviderResult<List<ProviderAlbum>> =
        withSession { s -> api.likedAlbums(s.accessToken, s.uid) }

    override suspend fun album(albumId: String): ProviderResult<ProviderAlbumTracks> =
        withSession { s -> api.album(s.accessToken, albumId) }

    suspend fun albumDetails(albumId: String): ProviderResult<YandexAlbumDetails> =
        withSession { s -> api.albumDetails(s.accessToken, albumId) }

    /**
     * Lyrics per track. A result is reused for a while, so reopening the panel does not ask the service again.
     * Keyed by account generation and emptied whenever the generation changes; at most [LYRICS_CACHE_LIMIT] entries.
     */
    private val lyricsLock = Any()
    /** The last good radio settings catalog per account; see [waveSettingsCatalog]. */
    private val waveCatalogCache = YandexWaveCatalogCache()
    private val historyCache = YandexHistoryCache()
    private val trackDetailsCache = YandexTrackDetailsCache()

    suspend fun trackDetails(trackId: String): ProviderResult<YandexTrackDetails> = withSessionGen { s, _ ->
        trackDetailsCache.get(s.uid, trackId)?.let { return@withSessionGen ProviderResult.Success(it) }
        when (val res = api.trackDetails(s.accessToken, trackId)) {
            is ProviderResult.Failure -> res
            is ProviderResult.Success -> {
                trackDetailsCache.put(s.uid, res.value)
                res
            }
        }
    }

    suspend fun accountSettings(): ProviderResult<YandexAccountSettings> =
        withSessionGen { s, _ -> api.accountSettings(s.accessToken) }

    suspend fun setAccountSetting(key: String, value: String): ProviderResult<Unit> =
        withSessionGen { s, _ -> api.setAccountSetting(s.accessToken, key, value) }
    private val lyricsCache = object : LinkedHashMap<String, Pair<Long, ProviderResult<ProviderLyrics>>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, ProviderResult<ProviderLyrics>>>?): Boolean =
            size > LYRICS_CACHE_LIMIT
    }

    /**
     * One shared lyrics request per account generation and track. The second caller of the same track joins the
     * running request instead of starting another one. [lyricsLock] guards the cache, this map and the counters;
     * it is never held across a suspension, so a monitor never waits for the network or another coroutine.
     * An entry is removed when its request ends, when its last subscriber cancels, or when its generation is
     * invalidated. The [epoch] is part of the entry identity: a completion from an older epoch is never cached.
     */
    private class LyricsInFlight(
        val requestKey: LyricsRequestKey,
        val cacheKey: String,
        val generation: Long,
        val cancellation: YandexLyricsCancellation,
        val epoch: Long,
    ) {
        lateinit var deferred: Deferred<ProviderResult<ProviderLyrics>>
        var subscribers = 0
    }

    private data class LyricsRequestKey(val generation: Long, val trackId: String)

    private val lyricsInFlight = mutableMapOf<LyricsRequestKey, LyricsInFlight>()
    private var lyricsEpoch = 0L
    private val lyricsRequestScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Number of cached lyrics results. For tests. */
    internal fun lyricsCacheSize(): Int = synchronized(lyricsLock) { lyricsCache.size }

    /** Number of shared lyrics requests still tracked. For tests. */
    internal fun lyricsInFlightCount(): Int = synchronized(lyricsLock) { lyricsInFlight.size }

    override fun invalidateLyrics(trackId: String) {
        val gen = generation
        synchronized(lyricsLock) {
            lyricsCache.remove("$gen:$trackId")
            // Leave subscribers already waiting on the old request alone, but make its late result unable to
            // enter the cache or serve a new caller for the same track.
            lyricsInFlight.remove(LyricsRequestKey(gen, trackId))
            lyricsEpoch += 1
        }
    }

    private fun lyricsTtl(result: ProviderResult<ProviderLyrics>): Long =
        if (result is ProviderResult.Success) YandexConfig.LYRICS_OK_TTL_MS else YandexConfig.LYRICS_FAILED_TTL_MS

    /** A failure that says something about the track is kept; one that says something about the session or network is not. */
    private fun isCacheable(result: ProviderResult<ProviderLyrics>): Boolean = when (result) {
        is ProviderResult.Success -> true
        is ProviderResult.Failure -> when (result.failure) {
            MusicProviderFailure.NotFound,
            MusicProviderFailure.ServiceChanged,
            MusicProviderFailure.Unknown -> true
            else -> false
        }
    }

    override suspend fun lyrics(trackId: String): ProviderResult<ProviderLyrics> = cancellableYandexLyrics {
        lookupLyrics(trackId)
    }

    private suspend fun lookupLyrics(trackId: String): ProviderResult<ProviderLyrics> {
        val gen = generation
        val cacheKey = "$gen:$trackId"
        val requestKey = LyricsRequestKey(gen, trackId)
        val request = synchronized(lyricsLock) {
            val at = now()
            val entry = lyricsCache[cacheKey]
            if (entry != null) {
                if (at - entry.first < lyricsTtl(entry.second)) return entry.second
                lyricsCache.remove(cacheKey)
            }
            val active = lyricsInFlight[requestKey]
            if (active != null) {
                active.subscribers += 1
                active
            } else {
                val created = LyricsInFlight(
                    requestKey = requestKey,
                    cacheKey = cacheKey,
                    generation = gen,
                    cancellation = YandexLyricsCancellation(),
                    epoch = ++lyricsEpoch,
                )
                created.deferred = lyricsRequestScope.async(start = CoroutineStart.LAZY) {
                    runLyricsRequest(created, trackId)
                }
                created.subscribers = 1
                lyricsInFlight[requestKey] = created
                created
            }
        }
        try {
            coroutineContext.ensureActive()
            request.deferred.start()
            return request.deferred.await()
        } finally {
            releaseLyricsRequest(request)
        }
    }

    /**
     * Runs the shared request under its own cancellation token. A peer cancel only leaves the request subscribed;
     * the last subscriber cancels [LyricsInFlight.cancellation] and the job, which is what aborts an active
     * transport or its rate-limit fallback. The result is cached only while this exact epoch is still current.
     */
    private suspend fun runLyricsRequest(
        request: LyricsInFlight,
        trackId: String,
    ): ProviderResult<ProviderLyrics> {
        try {
            return cancellableYandexLyrics(request.cancellation) {
                val outcome = withSessionGen(request.generation) { s, _ ->
                    ProviderResult.Success(api.lyricsWithReport(s.accessToken, trackId))
                }
                val result = when (outcome) {
                    is ProviderResult.Success -> {
                        val (result, report) = outcome.value
                        if (result is ProviderResult.Failure) lyricsDiagnostics = "lyricsFailure=${result.failure}; $report"
                        result
                    }
                    is ProviderResult.Failure -> ProviderResult.Failure(outcome.failure)
                }
                if (isCacheable(result)) {
                    // Same lock order as account-generation changes: refreshLock, then lyricsLock.
                    refreshLock.withLyricsCancellation {
                        synchronized(lyricsLock) {
                            val current = lyricsInFlight[request.requestKey]
                            if (generation == request.generation &&
                                current != null &&
                                current === request &&
                                current.epoch == request.epoch
                            ) {
                                val stored = now()
                                val expired = lyricsCache.entries.filter { stored - it.value.first >= lyricsTtl(it.value.second) }
                                expired.forEach { lyricsCache.remove(it.key) }
                                lyricsCache[request.cacheKey] = stored to result
                            }
                        }
                    }
                }
                result
            }
        } finally {
            synchronized(lyricsLock) {
                if (lyricsInFlight[request.requestKey] === request) lyricsInFlight.remove(request.requestKey)
            }
        }
    }

    /** Drops one subscriber; the last one cancels the request and frees its map entry. Never under a lock. */
    private fun releaseLyricsRequest(request: LyricsInFlight) {
        val cancel = synchronized(lyricsLock) {
            if (request.subscribers <= 0) {
                false
            } else {
                request.subscribers -= 1
                if (request.subscribers > 0) {
                    false
                } else {
                    val active = !request.deferred.isCompleted
                    if (lyricsInFlight[request.requestKey] === request) lyricsInFlight.remove(request.requestKey)
                    active
                }
            }
        }
        if (cancel) {
            request.cancellation.cancel()
            request.deferred.cancel()
        }
    }

    override suspend fun audio(trackId: String): ProviderResult<ProviderAudio> = withSession { s ->
        if (!s.hasSubscription) ProviderResult.Failure(MusicProviderFailure.SubscriptionRequired)
        else api.audio(s.accessToken, trackId)
    }

    /**
     * A karaoke or smart-preview file. The provider does not pre-check the subscription: the service decides what it
     * serves, and an answer with the original quality instead of the requested one is reported as NotFound.
     */
    override suspend fun specialAudio(trackId: String, kind: ProviderSpecialAudio): ProviderResult<ProviderAudio> =
        withSession { s -> api.specialAudio(s.accessToken, trackId, kind) }

    override suspend fun trailer(trackId: String): ProviderResult<ProviderTrailer> = withSession { s ->
        when (val result = api.trailer(s.accessToken, trackId)) {
            is ProviderResult.Failure -> result
            is ProviderResult.Success -> ProviderResult.Success(ProviderTrailer(result.value.durationMs))
        }
    }

    // «Моя волна» ---------------------------------------------------------------------------------------------------

    /**
     * Starts a radio session from [seeds]. Without a subscription nothing would play, so it fails at once. The calls
     * of a wave carry the [generation] (see [accountGeneration]) the wave belongs to: the session is captured under
     * the lock only if it is still that sign-in, otherwise the call fails with NotSignedIn before any request.
     */
    suspend fun waveStart(
        generation: Long,
        seeds: List<String>,
        queue: List<String>,
        includeWaveModel: Boolean = false,
    ): ProviderResult<YandexWaveBatch> =
        withSessionGen(generation) { s, _ ->
            if (!s.hasSubscription) ProviderResult.Failure(MusicProviderFailure.SubscriptionRequired)
            else api.waveStart(s.accessToken, seeds, queue, includeWaveModel)
        }

    suspend fun waveNext(generation: Long, sessionId: String, queue: List<String>): ProviderResult<YandexWaveBatch> =
        withSessionGen(generation) { s, _ -> api.waveNext(s.accessToken, sessionId, queue) }

    suspend fun waveFeedback(generation: Long, sessionId: String, event: YandexWaveEvent, batchId: String?): ProviderResult<Unit> =
        withSessionGen(generation) { s, _ -> api.waveFeedback(s.accessToken, sessionId, event, batchId) }

    /**
     * The server's radio settings groups for the signed-in account (read-only). A good answer is kept per account in
     * [waveCatalogCache]; a failure changes nothing. Nothing reads the cache yet, so the sheet is unchanged.
     */
    suspend fun waveSettingsCatalog(): ProviderResult<YandexWaveCatalog> = withSessionGen { s, _ ->
        when (val catalog = api.waveSettings(s.accessToken)) {
            is ProviderResult.Failure -> catalog
            is ProviderResult.Success -> {
                waveCatalogCache.put(s.uid, catalog.value)
                catalog
            }
        }
    }

    // Session handling --------------------------------------------------------------------------------------------

    private suspend fun <T> withSession(block: (YandexSession) -> ProviderResult<T>): ProviderResult<T> =
        withSessionGen { session, _ -> block(session) }

    /**
     * Runs [block] with a valid session. Refreshes the token first when it is about to expire, and once more
     * when the service answers 401. A refused refresh token signs the user out. The block also gets the account
     * generation the request belongs to. If the account changes at any point, the result is NotSignedIn: the
     * request never switches to another account and never publishes what an old account got.
     */
    private suspend fun <T> withSessionGen(block: suspend (YandexSession, Long) -> ProviderResult<T>): ProviderResult<T> =
        withSessionGen(null, block)

    /**
     * As above. When [expectedGeneration] is not null, the session is captured only if the stored generation equals it,
     * checked in the same locked block that reads the store: a sign-in that completed after the caller looked can never
     * lend its token to the caller's request.
     */
    private suspend fun <T> withSessionGen(
        expectedGeneration: Long?,
        block: suspend (YandexSession, Long) -> ProviderResult<T>,
    ): ProviderResult<T> =
        withContext(Dispatchers.IO) {
            if (!isConfigured()) return@withContext ProviderResult.Failure(MusicProviderFailure.Unavailable)
            val (stored, gen) = refreshLock.withLyricsCancellation { store.load() to generation }
            if (expectedGeneration != null && gen != expectedGeneration) {
                return@withContext ProviderResult.Failure(MusicProviderFailure.NotSignedIn)
            }
            if (stored == null) return@withContext ProviderResult.Failure(MusicProviderFailure.NotSignedIn)
            val current = when (val fresh = ensureFresh(stored, gen)) {
                is ProviderResult.Failure -> return@withContext fresh
                is ProviderResult.Success -> fresh.value
            }
            val first = block(current, gen)
            if ((first as? ProviderResult.Failure)?.failure != MusicProviderFailure.SessionExpired) {
                return@withContext if (generation == gen) first else ProviderResult.Failure(MusicProviderFailure.NotSignedIn)
            }
            val retried = if (current.refreshToken == null) {
                first
            } else {
                when (val refreshed = refresh(current, gen)) {
                    is ProviderResult.Failure -> return@withContext refreshed
                    is ProviderResult.Success -> block(refreshed.value, gen)
                }
            }
            // Still rejected after the attempt: the session cannot be recovered, so the user is signed out here,
            // but only if it is still the session this request belongs to.
            if ((retried as? ProviderResult.Failure)?.failure == MusicProviderFailure.SessionExpired) {
                return@withContext if (clearSessionIf(gen)) retried else ProviderResult.Failure(MusicProviderFailure.NotSignedIn)
            }
            if (generation == gen) retried else ProviderResult.Failure(MusicProviderFailure.NotSignedIn)
        }

    private fun ensureFresh(session: YandexSession, gen: Long): ProviderResult<YandexSession> =
        if (session.refreshToken == null || session.expiresAtMs - now() > REFRESH_MARGIN_MS) {
            ProviderResult.Success(session)
        } else {
            refresh(session, gen)
        }

    /** Refreshes the token of the session of generation [gen]. When the account changed meanwhile, nothing is done. */
    private fun refresh(session: YandexSession, gen: Long): ProviderResult<YandexSession> {
        var signedOut = false
        val result: ProviderResult<YandexSession> = refreshLock.withLyricsCancellation {
            if (generation != gen) {
                ProviderResult.Failure(MusicProviderFailure.NotSignedIn)
            } else {
                // Another thread may have refreshed while this one waited for the lock. Same generation, same account.
                val latest = store.load()
                val refreshToken = session.refreshToken
                if (latest == null) {
                    ProviderResult.Failure(MusicProviderFailure.NotSignedIn)
                } else if (latest.accessToken != session.accessToken) {
                    ProviderResult.Success(latest)
                } else if (refreshToken == null) {
                    ProviderResult.Failure(MusicProviderFailure.SessionExpired)
                } else {
                    when (val refreshed = auth.refresh(refreshToken)) {
                        is ProviderResult.Failure -> {
                            if (refreshed.failure == MusicProviderFailure.SessionExpired) {
                                store.clear()
                                bumpGeneration()
                                publish(MusicProviderState.SignedOut)
                                signedOut = true
                            }
                            refreshed
                        }
                        is ProviderResult.Success -> {
                            val updated = session.copy(
                                accessToken = refreshed.value.accessToken,
                                refreshToken = refreshed.value.refreshToken ?: refreshToken,
                                expiresAtMs = refreshed.value.expiresAtMs,
                            )
                            store.save(updated)
                            ProviderResult.Success(updated)
                        }
                    }
                }
            }
        }
        if (signedOut) runCatching { onSignedOut() }
        return result
    }

    private fun YandexSession.toAccount(): MusicProviderAccount =
        MusicProviderAccount(uid = uid, displayName = displayName, hasSubscription = hasSubscription)

    private inline fun <T, R> ProviderResult<T>.map(transform: (T) -> R): ProviderResult<R> = when (this) {
        is ProviderResult.Success -> ProviderResult.Success(transform(value))
        is ProviderResult.Failure -> this
    }

    private companion object {
        /** Refresh this long before the access token expires. */
        const val REFRESH_MARGIN_MS = 5 * 60_000L

        /** Most lyrics results kept at once. */
        const val LYRICS_CACHE_LIMIT = 64
    }
}

private const val TAG_SUBSCRIPTION = "BeyGramYandexPlus"

/** Who is signed in and under which sign-in generation (see [YandexMusicProvider.accountGeneration]). */
internal data class YandexAccountIdentity(val uid: String, val generation: Long)
