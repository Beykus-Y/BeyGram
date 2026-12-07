package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderAlbum
import com.beykus.beygram.data.music.provider.ProviderAlbumTracks
import com.beykus.beygram.data.music.provider.ProviderArtistRef
import com.beykus.beygram.data.music.provider.ProviderAudio
import com.beykus.beygram.data.music.provider.ProviderAudioOrigin
import com.beykus.beygram.data.music.provider.ProviderLyrics
import com.beykus.beygram.data.music.provider.ProviderPlaylist
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.music.provider.ProviderSpecialAudio
import com.beykus.beygram.data.music.provider.ProviderTrack
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.UUID

/** One batch of radio tracks and the session it belongs to. */
internal data class YandexWaveBatch(
    val sessionId: String,
    val batchId: String?,
    val tracks: List<ProviderTrack>,
    /** The service no longer knows the session; a new one has to be started. */
    val unknownSession: Boolean,
    /** The session ended on the service side; a new one has to be started. */
    val terminated: Boolean,
    /** Seeds the service took for this session. Empty when the answer does not describe them (personal wave). */
    val acceptedSeeds: List<YandexWaveSeedRef> = emptyList(),
    /** The seed the service chose as the wave's description. */
    val descriptionSeed: YandexWaveSeedRef? = null,
    /** The wave itself: name, description and type, when the answer carries it (Q2V with `includeWaveModel`). */
    val wave: YandexWaveInfo? = null,
)

/** Detailed album payload with per-disc [volumes], optional [genre]/[labels] metadata and [relatedReleases]. */
internal data class YandexAlbumDetails(
    val album: ProviderAlbum,
    val volumes: List<List<ProviderTrack>>,
    val genre: String?,
    val labels: List<String>,
    /** Other versions/releases of this album the service lists in `duplicates`; empty when it reports none. */
    val relatedReleases: List<ProviderAlbum> = emptyList(),
) {
    val tracks: List<ProviderTrack> get() = volumes.flatten()
}

/** Account data needed by the provider. */
internal data class YandexAccount(
    val uid: String,
    val displayName: String,
    val hasPlus: Boolean,
    val plusSummary: String = "",
)

/**
 * Requests and response mapping for the endpoints the app uses. Every call returns a [ProviderResult]; no
 * exception leaves this class. Unknown fields are ignored, and a missing required field gives ServiceChanged.
 */
internal open class YandexApi(
    private val http: YandexHttp,
    /** Lyrics signing key. Blank means lyrics are unavailable. Injectable for tests. */
    private val lyricsSignKey: () -> String = { YandexConfig.lyricsSignKey },
    /** Clock for the lyrics timeStamp, in milliseconds. Injectable for tests. */
    private val clock: () -> Long = { System.currentTimeMillis() },
    /** Optional redacted shape report of video/canvas fields on fetched track arrays. */
    private val onCanvasDiagnostics: (String) -> Unit = {},
) {

    private val lyricsClient = YandexLyricsClient(http, clock)

    open fun account(token: String): ProviderResult<YandexAccount> = call(token, "/account/status") { root ->
        parseAccountStatus(root)
    }

    /** Fetches extended track credits and supplement description (`GET /tracks/{id}/credits`, `/supplement`). */
    fun trackDetails(token: String, trackId: String): ProviderResult<YandexTrackDetails> {
        val id = encode(trackId)
        val creditsRes = call(token, "/tracks/$id/credits") { root -> parseTrackCredits(root) }
        val supplementRes = call(token, "/tracks/$id/supplement") { root -> parseTrackSupplement(root) }
        if (creditsRes is ProviderResult.Failure && supplementRes is ProviderResult.Failure) {
            return creditsRes
        }
        val credits = (creditsRes as? ProviderResult.Success)?.value.orEmpty()
        val description = (supplementRes as? ProviderResult.Success)?.value
        return ProviderResult.Success(YandexTrackDetails(trackId = trackId, credits = credits, description = description))
    }

    /** Reads confirmed Yandex account settings (`GET /account/settings`). */
    fun accountSettings(token: String): ProviderResult<YandexAccountSettings> =
        call(token, "/account/settings") { root -> parseAccountSettings(root) }

    /** Updates one Yandex account setting (`POST /account/settings`, form-encoded). */
    fun setAccountSetting(token: String, key: String, value: String): ProviderResult<Unit> =
        callStatus(token, "/account/settings", mapOf(key to value))

    fun search(token: String, text: String, limit: Int): ProviderResult<List<ProviderTrack>> {
        val query = "text=${encode(text)}&type=track&page=0&nocorrect=false"
        return call(token, "/search", query) { root ->
            root.result().optJSONObject("tracks")?.optJSONArray("results")?.tracks()?.take(limit).orEmpty()
        }
    }

    /** Liked track ids, newest first as the service returns them. */
    fun likedTrackIds(token: String, uid: String): ProviderResult<List<String>> =
        call(token, "/users/$uid/likes/tracks") { root -> parseLibraryTrackIds(root) }

    /**
     * Ids of the tracks the user has disliked, from `GET /users/{uid}/dislikes/tracks` (`result.library.tracks[].id`).
     * Read-only and not yet shown anywhere. Shape cross-checked against other clients (#1287 comment 7309295938, §6.3);
     * not yet a live answer.
     */
    fun dislikedTrackIds(token: String, uid: String): ProviderResult<List<String>> =
        call(token, "/users/$uid/dislikes/tracks") { root -> parseLibraryTrackIds(root) }

    /**
     * Tracks and sections (artists, albums, playlists) in one `type=all` search, so one request is spent per query. The
     * tracks come from `tracks.results`, the sections from [parseSearchSections]. Read-only. Shape cross-checked against
     * other clients (#1287 comment 7309295938, §3); not yet a live answer.
     */
    fun searchAll(token: String, uid: String, text: String, trackLimit: Int, sectionLimit: Int): ProviderResult<YandexSearchAll> {
        val query = "text=${encode(text)}&type=all&page=0&nocorrect=false"
        return call(token, "/search", query) { root ->
            val tracks = root.result().optJSONObject("tracks")?.optJSONArray("results")?.tracks()
                ?.take(trackLimit.coerceAtLeast(0)).orEmpty()
            YandexSearchAll(tracks = tracks, sections = parseSearchSections(root, uid, sectionLimit))
        }
    }

    /**
     * One page of a single-type search, for the «show all» category list. [type] selects the section; [page] counts
     * from 0. The path and parameters follow the cross-checked contract (#1287 comment 7309295938, §3.6); the official
     * client pages a single type this way. Read-only; not yet a live answer.
     */
    fun searchPage(token: String, uid: String, text: String, type: YandexSearchType, page: Int, limit: Int): ProviderResult<YandexSearchPage> {
        val query = "text=${encode(text)}&type=${type.wire}&page=${page.coerceAtLeast(0)}&nocorrect=false"
        return call(token, "/search", query) { root -> parseSearchPage(root, uid, type, limit) }
    }

    /**
     * Tracks of this artist the account already knows: first the ones in its collection, then ones heard in the wave
     * (`GET /artists/{id}/familiar-you`). Each entry may wrap the track in a `track` object. Read-only; the path and
     * limits follow yamusic-rs (`artist_familiar`), not yet a live answer. An empty list is normal, not an error.
     */
    fun artistFamiliar(token: String, artistId: String, limit: Int): ProviderResult<List<ProviderTrack>> =
        call(
            token,
            "/artists/${encode(artistId)}/familiar-you",
            "waveTracksLimit=100&collectionTracksLimit=100&collectionAlbumsLimit=20",
        ) { root ->
            val result = root.result()
            val seen = HashSet<String>()
            val out = ArrayList<ProviderTrack>()
            for (key in listOf("collection", "wave")) {
                val array = result.optJSONObject(key)?.optJSONArray("tracks") ?: JSONArray()
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val track = parseTrack(item.optJSONObject("track") ?: item) ?: continue
                    if (seen.add(track.trackId)) out += track
                }
            }
            out.take(limit.coerceAtLeast(0))
        }

    /**
     * Tracks similar to [trackId] (`GET /tracks/{id}/similar`, `result.similarTracks`). Read-only; cross-checked against
     * yamusic-rs (`similar_tracks`) and the OpenAPI `SimilarTracks` schema, not yet a live answer. Empty when none.
     */
    fun similarTracks(token: String, trackId: String, limit: Int): ProviderResult<List<ProviderTrack>> =
        call(token, "/tracks/${encode(trackId)}/similar") { root ->
            val array = root.result().optJSONArray("similarTracks") ?: JSONArray()
            (0 until array.length()).mapNotNull { index -> array.optJSONObject(index)?.let { parseTrack(it) } }
                .take(limit.coerceAtLeast(0))
        }

    /**
     * Any public playlist by its web uuid (`GET /playlist/{uuid}`), not only ones the account owns or follows. The path
     * is confirmed by MarshalX (`playlist`); not yet a live answer. The answer is the playlist header.
     */
    fun playlistByUuid(token: String, uid: String, uuid: String): ProviderResult<ProviderPlaylist> =
        call(token, "/playlist/${encode(uuid)}") { root -> parsePlaylist(root.result(), uid) }

    /**
     * A playlist by its owner's login and kind (`GET /users/{login}/playlists/{kind}`), the form web share links use.
     * The path is confirmed; whether the service accepts a login in place of the numeric uid is not yet live-checked,
     * so a refusal is reported as a failure and the caller falls back to the browser. The answer is the playlist header.
     */
    fun playlistByOwner(token: String, uid: String, owner: String, kind: String): ProviderResult<ProviderPlaylist> =
        call(token, "/users/${encode(owner)}/playlists/${encode(kind)}", "rich-tracks=false") { root ->
            parsePlaylist(root.result(), uid)
        }

    /**
     * One discography list of an artist, newest first: [path] is `direct-albums` (studio albums and singles),
     * `also-albums` (compilations) or `discography-albums` (everything). One page of up to 200. Read-only. The paths and
     * the sort follow the cross-checked contract (#1287 comment 7309295938, §4.5); not yet a live answer.
     */
    fun artistAlbums(token: String, artistId: String, limit: Int, path: String = "direct-albums"): ProviderResult<List<ProviderAlbum>> =
        call(token, "/artists/${encode(artistId)}/$path", "page=0&page-size=200&sort-by=year") { root ->
            val array = root.result().optJSONArray("albums") ?: JSONArray()
            // The server mixes the order even with sort-by=year (§4.5); the official client sorts newest first itself.
            (0 until array.length()).mapNotNull { index -> array.optJSONObject(index)?.let { parseAlbum(it) } }
                .distinctBy { it.id }
                .sortedByDescending { it.year ?: 0 }
                .take(limit.coerceAtLeast(0))
        }

    /** One artist's page: popular tracks, albums and similar artists. Read-only; the path and fields are not verified. */
    fun artistPage(token: String, artistId: String, limit: Int): ProviderResult<YandexArtistPage> =
        call(token, "/artists/${encode(artistId)}/brief-info") { root -> parseArtistPage(root, limit) }

    /** A landing page skeleton by id. Read-only; the path and block shape follow the cross-checked contract, not a live answer. */
    fun landingSkeleton(token: String, landingId: String, limit: Int): ProviderResult<YandexLandingSkeleton> =
        call(token, "/landing/skeleton/${encode(landingId)}") { root -> parseLandingSkeleton(root, limit) }

    /**
     * One page of a collection block, read from the block's `source.uri` exactly as the skeleton gives it (the contract
     * forbids building the path from the block id). `page` counts from 0; the page-size parameter is kebab-case. An empty
     * page is the end. The query is added after any query the uri already has.
     */
    fun collectionEntities(
        token: String,
        uid: String,
        sourceUri: String,
        page: Int,
        pageSize: Int,
    ): ProviderResult<YandexCollectionBlock> {
        val path = sourceUri.substringBefore('?')
        val existing = sourceUri.substringAfter('?', "")
        val query = listOf(existing, "page=$page", "page-size=$pageSize").filter { it.isNotBlank() }.joinToString("&")
        return call(token, path, query = query) { root -> parseCollectionEntities(root, uid, pageSize) }
    }

    /** The new-releases block (`newReleases` array), read the same way as the other landing blocks. */
    fun newReleases(token: String, blockId: String, limit: Int): ProviderResult<List<ProviderAlbum>> =
        call(token, "/landing/block/${encode(blockId)}") { root -> parseNewReleases(root, limit) }

    /** The wheel for the given wave seeds (`POST /wheel/new`). An empty card list is a normal answer, not an error. */
    /** The wave wheel for the given seeds, falling back to `{}` when a seeded answer has no items. */
    fun wheel(token: String, seeds: List<String>): ProviderResult<YandexWheel> {
        val primary = call(token, "/wheel/new", json = wheelRequestBody(seeds)) { root -> parseWheel(root) }
        if (primary is ProviderResult.Success && primary.value.items.isEmpty() && seeds.isNotEmpty()) {
            val fallback = call(token, "/wheel/new", json = JSONObject()) { root -> parseWheel(root) }
            if (fallback is ProviderResult.Success && fallback.value.items.isNotEmpty()) return fallback
        }
        return primary
    }

    /** Reports a `VIEW` or `CLICK` feedback event for a wheel card. */
    fun wheelFeedback(
        token: String,
        wheelId: String,
        eventType: String,
        itemType: String,
        itemId: String,
        position: Int,
        timestampMs: Long = clock(),
    ): ProviderResult<Unit> = call(
        token,
        "/wheel/feedbacks",
        json = wheelFeedbackBody(wheelId, eventType, itemType, itemId, position, timestampMs),
    ) { Unit }

    /**
     * Reads the user's listening history (`GET /music-history?fullModelsCount=50`), resolving missing `fullModel`
     * entries via `POST /music-history/items` in bounded chunks of 200 (capped at [YANDEX_HISTORY_MAX_TRACKS]).
     */
    fun listeningHistory(token: String): ProviderResult<List<YandexHistoryDay>> =
        call(token, "/music-history", "fullModelsCount=50") { root ->
            val missing = collectMissingHistoryItems(root, YANDEX_HISTORY_MAX_TRACKS)
            if (missing.isNotEmpty()) {
                for (chunk in missing.chunked(200)) {
                    val body = JSONObject().put("items", JSONArray(chunk))
                    val response = try {
                        http.postJson(YandexConfig.API_BASE + "/music-history/items", body.toString(), token)
                    } catch (_: IOException) {
                        break
                    }
                    if (response.code !in 200..299) break
                    try {
                        mergeHistoryFullModels(root, JSONObject(response.body))
                    } catch (_: JSONException) {
                        break
                    }
                }
            }
            parseMusicHistory(root, YANDEX_HISTORY_MAX_TRACKS) { parseTrack(it) }
        }

    fun tracksByIds(token: String, ids: List<String>): ProviderResult<List<ProviderTrack>> {
        val result = mutableListOf<ProviderTrack>()
        for (chunk in ids.chunked(YandexConfig.TRACK_CHUNK)) {
            val part = call(token, "/tracks", form = mapOf("track-ids" to chunk.joinToString(","))) { root ->
                root.resultArray().tracks()
            }
            when (part) {
                is ProviderResult.Success -> result += part.value
                is ProviderResult.Failure -> return part
            }
        }
        return ProviderResult.Success(result)
    }

    open fun setLiked(token: String, uid: String, trackId: String, liked: Boolean): ProviderResult<Unit> {
        val action = if (liked) "add-multiple" else "remove"
        return call(token, "/users/$uid/likes/tracks/$action", form = mapOf("track-ids" to trackId)) { Unit }
    }

    /**
     * Creates a playlist. [visibility] is `private` or `public`. The answer is the playlist header: its `kind` and
     * `revision` are what the next writes need (#1287 comment 7319143840).
     */
    fun createPlaylist(token: String, uid: String, title: String, visibility: String, description: String?): ProviderResult<YandexPlaylistHeader> {
        val form = mutableMapOf("title" to title, "visibility" to visibility)
        description?.takeIf { it.isNotBlank() }?.let { form["description"] = it }
        return call(token, "/users/$uid/playlists/create", form = form) { root -> parsePlaylistHeader(root) }
    }

    /** Renames a playlist. The answer is its new header. [kind] is the playlist's kind, not its `uid:kind`. */
    fun renamePlaylist(token: String, uid: String, kind: String, name: String): ProviderResult<YandexPlaylistHeader> =
        playlistValueWrite(token, uid, kind, "name", name)

    /** Sets the description of a playlist. The answer is its new header. */
    fun setPlaylistDescription(token: String, uid: String, kind: String, description: String): ProviderResult<YandexPlaylistHeader> =
        playlistValueWrite(token, uid, kind, "description", description)

    /** Sets a playlist to `private` or `public`. The answer is its new header. */
    fun setPlaylistVisibility(token: String, uid: String, kind: String, visibility: String): ProviderResult<YandexPlaylistHeader> =
        playlistValueWrite(token, uid, kind, "visibility", visibility)

    /** Deletes a playlist. Success is any 2xx answer. */
    fun deletePlaylist(token: String, uid: String, kind: String): ProviderResult<Unit> = try {
        val response = http.post(YandexConfig.API_BASE + "/users/$uid/playlists/$kind/delete", emptyMap(), token)
        if (response.code in 200..299) ProviderResult.Success(Unit)
        else ProviderResult.Failure(YandexAuth.failureForCode(response.code))
    } catch (e: IOException) {
        ProviderResult.Failure(MusicProviderFailure.Network)
    }

    private fun playlistValueWrite(token: String, uid: String, kind: String, field: String, value: String): ProviderResult<YandexPlaylistHeader> =
        call(token, "/users/$uid/playlists/$kind/$field", form = mapOf("value" to value)) { root -> parsePlaylistHeader(root) }

    /**
     * Likes or unlikes an album, an artist or a playlist. Success is any 2xx answer: these calls have no revision. The
     * form key is camelCase, as the official Android client sends it (#1287 comment 7319143840). A playlist id is
     * `uid:kind`.
     */
    fun setLikedCollection(token: String, uid: String, kind: YandexLikeKind, id: String, liked: Boolean): ProviderResult<Unit> {
        val action = if (liked) "add-multiple" else "remove"
        return callStatus(token, "/users/$uid/likes/${kind.path}/$action", mapOf(kind.formKey to id))
    }

    /** A call whose only answer that matters is its status: any 2xx is success, and the body is not read. */
    private fun callStatus(token: String, path: String, form: Map<String, String>): ProviderResult<Unit> = try {
        val response = http.post(YandexConfig.API_BASE + path, form, token)
        if (response.code in 200..299) ProviderResult.Success(Unit)
        else ProviderResult.Failure(YandexAuth.failureForCode(response.code))
    } catch (e: IOException) {
        ProviderResult.Failure(MusicProviderFailure.Network)
    }

    /**
     * Applies [ops] to a playlist's tracks, counted from the snapshot that [revision] names (#1287 comment 7319143840).
     * A stale revision answers 412: that is [YandexChangeOutcome.RevisionConflict], and the caller must reread the
     * playlist and count again. It must not retry the same indexes blindly.
     */
    fun changePlaylist(token: String, uid: String, kind: String, revision: Long, ops: List<JSONObject>): YandexChangeOutcome {
        val url = YandexConfig.API_BASE + "/users/$uid/playlists/$kind/change-relative?revision=$revision"
        return try {
            val response = http.post(url, mapOf("diff" to playlistDiff(ops).toString()), token)
            classifyChangeAnswer(response.code, response.body)
        } catch (e: IOException) {
            YandexChangeOutcome.Failed(MusicProviderFailure.Network)
        }
    }

    /** Reads a playlist's fresh header (revision, track count, and track ids) before a `change-relative` write. */
    fun playlistHeader(token: String, uid: String, kind: String): ProviderResult<YandexPlaylistHeader> =
        call(token, "/users/$uid/playlists/$kind", query = "rich-tracks=false") { root -> parsePlaylistHeader(root) }

    /** Dislikes or undislikes an artist (`POST /users/{uid}/dislikes/artists/{add-multiple|remove}`, kebab `artist-ids`). */
    fun setArtistDisliked(token: String, uid: String, artistId: String, disliked: Boolean): ProviderResult<Unit> {
        val action = if (disliked) "add-multiple" else "remove"
        return callStatus(token, "/users/$uid/dislikes/artists/$action", mapOf("artist-ids" to artistId))
    }

    /**
     * Dislikes a track (or undoes it). The id is `trackId:albumId` when the album is known, as the other clients send it.
     * Success needs the answer's `result.revision`: a 200 without it is a failure, not proof of the change. Shape cross-
     * checked against other clients (#1287 comment 7309295938, §6); not yet a live answer.
     */
    fun setDisliked(token: String, uid: String, trackId: String, disliked: Boolean, albumId: String? = null): ProviderResult<Unit> {
        val action = if (disliked) "add-multiple" else "remove"
        val id = if (albumId.isNullOrBlank()) trackId else "$trackId:$albumId"
        return call(token, "/users/$uid/dislikes/tracks/$action", form = mapOf("track-ids" to id)) { root ->
            Unit.takeIf { root.result().has("revision") }
        }
    }

    fun playlists(token: String, uid: String): ProviderResult<List<ProviderPlaylist>> =
        call(token, "/users/$uid/playlists/list") { root ->
            val array = root.resultArray()
            (0 until array.length()).mapNotNull { index -> array.optJSONObject(index)?.let { parsePlaylist(it, uid) } }
        }

    /** Playlists of other users the account liked. Each entry may wrap the playlist in a `playlist` object. */
    fun likedPlaylists(token: String, uid: String): ProviderResult<List<ProviderPlaylist>> =
        call(token, "/users/$uid/likes/playlists") { root ->
            val array = root.resultArray()
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                parsePlaylist(item.optJSONObject("playlist") ?: item, uid)
            }
        }

    /** Liked albums. Each entry may wrap the album in an `album` object. */
    fun likedAlbums(token: String, uid: String): ProviderResult<List<ProviderAlbum>> =
        call(token, "/users/$uid/likes/albums", query = "rich=true") { root ->
            val array = root.resultArray()
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                parseAlbum(item.optJSONObject("album") ?: item)
            }
        }

    /** An album with its tracks; the service groups them by disc in `volumes`. */
    fun album(token: String, albumId: String): ProviderResult<ProviderAlbumTracks> =
        albumDetails(token, albumId).let { res ->
            when (res) {
                is ProviderResult.Failure -> res
                is ProviderResult.Success -> ProviderResult.Success(ProviderAlbumTracks(res.value.album, res.value.tracks))
            }
        }

    /** Detailed album response keeping disc `volumes` and optional `genre`/`labels` metadata. */
    fun albumDetails(token: String, albumId: String): ProviderResult<YandexAlbumDetails> =
        call(token, "/albums/$albumId/with-tracks") { root ->
            val result = root.result()
            val album = parseAlbum(result) ?: return@call null
            val volumesArray = result.optJSONArray("volumes") ?: JSONArray()
            val volumes = (0 until volumesArray.length()).map { disc ->
                volumesArray.optJSONArray(disc)?.tracks().orEmpty().map {
                    if (it.albumId == null) it.copy(albumId = album.id) else it
                }
            }.filter { it.isNotEmpty() }
            val genre = result.optionalString("genre")
            val labelsArray = result.optJSONArray("labels")
            val labels = if (labelsArray != null) {
                (0 until labelsArray.length()).mapNotNull { i ->
                    val entry = labelsArray.opt(i)
                    when (entry) {
                        is JSONObject -> entry.optionalString("name")
                        is String -> entry.takeIf { it.isNotBlank() }
                        else -> null
                    }
                }
            } else {
                emptyList()
            }
            val duplicatesArray = result.optJSONArray("duplicates") ?: JSONArray()
            val relatedReleases = (0 until duplicatesArray.length())
                .mapNotNull { index -> duplicatesArray.optJSONObject(index)?.let { parseAlbum(it) } }
                .filter { it.id != album.id }
                .distinctBy { it.id }
            YandexAlbumDetails(album = album, volumes = volumes, genre = genre, labels = labels, relatedReleases = relatedReleases)
        }

    /** The radio settings groups the server offers. Read-only; the answer is parsed defensively (see [parseWaveCatalog]). */
    fun waveSettings(token: String): ProviderResult<YandexWaveCatalog> =
        call(token, "/rotor/wave/settings") { root -> parseWaveCatalog(root) }

    /**
     * Starts a radio session («Моя волна» for [YandexWave.MY_WAVE_SEED]). [queue] lists tracks already heard, as
     * `id:albumId`, so a replacement session does not repeat them. [includeWaveModel] asks for the wave object
     * (name, description, type) and the interactive mode of a Q2V wave; the personal wave leaves both off.
     */
    open fun waveStart(
        token: String,
        seeds: List<String>,
        queue: List<String>,
        includeWaveModel: Boolean = false,
    ): ProviderResult<YandexWaveBatch> {
        val body = YandexWave.startBody(seeds, queue, includeWaveModel)
        return call(token, "/rotor/session/new", json = body) { root -> parseWaveBatch(root, sessionId = null) }
    }

    /** The next batch of a radio session. [queue] lists the tracks the session already gave, as `id:albumId`. */
    open fun waveNext(token: String, sessionId: String, queue: List<String>): ProviderResult<YandexWaveBatch> {
        val body = JSONObject().put("queue", JSONArray(queue.takeLast(YandexWave.QUEUE_HINT)))
        return call(token, "/rotor/session/${encode(sessionId)}/tracks", json = body) { root ->
            parseWaveBatch(root, sessionId)
        }
    }

    /**
     * One listening event of a radio session, so the wave learns from it. [trackId] is `id:albumId`; [playedSeconds]
     * is required for finished and skipped tracks. Answers are ignored beyond success or failure.
     */
    open fun waveFeedback(token: String, sessionId: String, event: YandexWaveEvent, batchId: String?): ProviderResult<Unit> {
        val body = JSONObject().put("event", event.toJson())
        if (batchId != null) body.put("batchId", batchId)
        if (event.type == YandexWaveEvent.RADIO_STARTED) body.put("from", YandexWave.FROM)
        return call(token, "/rotor/session/${encode(sessionId)}/feedback", json = body) { Unit }
    }

    /** Reads a session or next-batch answer. Null when the shape is not the expected one. */
    fun parseWaveBatch(root: JSONObject, sessionId: String?): YandexWaveBatch? {
        val result = root.result()
        val id = result.optString("radioSessionId").takeIf { it.isNotBlank() } ?: sessionId ?: return null
        val sequence = result.optJSONArray("sequence") ?: JSONArray()
        val tracks = (0 until sequence.length()).mapNotNull { index ->
            val entry = sequence.optJSONObject(index) ?: return@mapNotNull null
            val track = entry.optJSONObject("track") ?: return@mapNotNull null
            parseTrack(track, ProviderAudioOrigin.ROTOR)?.let { parsed ->
                val withParameters = parsed.copy(
                    audioMetadata = mergeRotorParameters(parsed.audioMetadata, entry.optJSONObject("trackParameters")),
                )
                if (entry.has("liked") && !entry.isNull("liked")) withParameters.copy(liked = entry.optBoolean("liked")) else withParameters
            }
        }
        val waveTrackObjects = JSONArray().apply {
            for (index in 0 until sequence.length()) {
                sequence.optJSONObject(index)?.optJSONObject("track")?.let(::put)
            }
        }
        trackCanvasShapeSummary(waveTrackObjects)?.let(onCanvasDiagnostics)
        return YandexWaveBatch(
            sessionId = id,
            batchId = result.optString("batchId").takeIf { it.isNotBlank() },
            tracks = tracks,
            unknownSession = result.optBoolean("unknownSession", false),
            terminated = result.optBoolean("terminated", false),
            acceptedSeeds = parseWaveSeeds(root),
            descriptionSeed = parseWaveDescriptionSeed(root),
            wave = parseWaveInfo(root),
        )
    }

    fun parsePlaylist(item: JSONObject, uid: String): ProviderPlaylist? {
        val kind = item.idOf("kind") ?: return null
        val title = item.optionalString("title") ?: return null
        val owner = item.optJSONObject("owner")
        val ownerUid = owner?.idOf("uid") ?: item.idOf("uid")
        return ProviderPlaylist(
            kind = kind,
            title = title,
            trackCount = item.optInt("trackCount", 0),
            coverUrl = coverUrl(item.optJSONObject("cover")?.optionalString("uri") ?: item.optionalString("ogImage")),
            isOwn = ownerUid == uid,
            ownerUid = ownerUid,
            ownerName = owner?.optionalString("name") ?: owner?.optionalString("login"),
            uuid = item.optionalString("playlistUuid"),
        )
    }

    fun parseAlbum(o: JSONObject): ProviderAlbum? {
        val id = o.idOf("id") ?: return null
        val title = o.optionalString("title") ?: return null
        val artists = o.optJSONArray("artists")?.let { array ->
            (0 until array.length()).mapNotNull { array.optJSONObject(it)?.optionalString("name") }
        }.orEmpty()
        val year = o.optInt("year", 0).takeIf { it > 0 }
            ?: o.optionalString("releaseDate")?.take(4)?.toIntOrNull()?.takeIf { it > 0 }
        return ProviderAlbum(
            id = id,
            title = title,
            artists = artists,
            year = year,
            trackCount = o.optInt("trackCount", 0),
            coverUrl = coverUrl(o.optionalString("coverUri") ?: o.optJSONObject("cover")?.optionalString("uri")),
            type = o.optionalString("type") ?: o.optionalString("albumType"),
        )
    }

    fun playlistTracks(token: String, uid: String, kind: String): ProviderResult<List<ProviderTrack>> =
        call(token, "/users/$uid/playlists/$kind") { root ->
            val items = root.result().optJSONArray("tracks") ?: JSONArray()
            val trackObjects = JSONArray()
            val parsed = (0 until items.length()).mapNotNull { index ->
                val item = items.optJSONObject(index) ?: return@mapNotNull null
                val trackObj = item.optJSONObject("track") ?: item
                trackObjects.put(trackObj)
                parseTrack(trackObj)
            }
            trackCanvasShapeSummary(trackObjects)?.let(onCanvasDiagnostics)
            parsed
        }

    /**
     * Lyrics as a link to a file. The request is signed (see [YandexSigning.lyricsSign]) with the SIGN_KEY secret; without
     * the key nothing is sent. LRC is asked first. When the service has no synced lyrics (404, a 2xx without a link, or a
     * file with no time-tagged line) one TEXT request follows. Track ids of the form "id:albumId" use the id only.
     * The file is fetched without the token. Returns the result and a redacted report: format, status codes, key names,
     * value types and line counts. No token, sign, link, lyrics text or track id goes into the report.
     */
    open fun lyricsWithReport(token: String, trackId: String): Pair<ProviderResult<ProviderLyrics>, String> =
        lyricsClient.lyricsWithReport(token, trackId, lyricsSignKey())

    fun lyrics(token: String, trackId: String): ProviderResult<ProviderLyrics> = lyricsWithReport(token, trackId).first

    /**
     * Full-track MP3 link from the download-info XML. Requires a subscription, which the provider checks first.
     * The link is short-lived: the provider requests it right before playback and never stores it.
     */
    fun audio(token: String, trackId: String): ProviderResult<ProviderAudio> {
        val options = call(token, "/tracks/$trackId/download-info") { root ->
            val array = root.resultArray()
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                if (item.optString("codec") != "mp3") return@mapNotNull null
                // Preview clips (about 30 seconds) are never full tracks, whatever the bitrate.
                if (item.optBoolean("preview")) return@mapNotNull null
                DownloadOption(
                    bitrateKbps = item.optInt("bitrateInKbps", 0),
                    url = item.optString("downloadInfoUrl"),
                    direct = item.optBoolean("direct"),
                )
            }.maxByOrNull { it.bitrateKbps }
        }
        val best = when (options) {
            is ProviderResult.Success -> options.value ?: return ProviderResult.Failure(MusicProviderFailure.ServiceChanged)
            is ProviderResult.Failure -> return options
        }
        if (best.url.isBlank()) return ProviderResult.Failure(MusicProviderFailure.ServiceChanged)
        if (best.direct) return ProviderResult.Success(ProviderAudio(best.url, "mp3", best.bitrateKbps))
        return fetchFile(best.url) { body ->
            val info = YandexSigning.parseDownloadInfo(body) ?: return@fetchFile null
            ProviderAudio(YandexSigning.directLink(info), "mp3", best.bitrateKbps)
        }
    }

    /**
     * A special audio file of a track (karaoke or smart preview) from the legacy authorized `/get-file-info`. The
     * service answers with the original (quality `nq`) when it has no such resource, which is reported as NotFound.
     * The link is short-lived and never stored.
     */
    fun specialAudio(token: String, trackId: String, kind: ProviderSpecialAudio): ProviderResult<ProviderAudio> {
        val timeStamp = (clock() / 1_000L).toString()
        val quality = YandexSpecialAudio.qualityOf(kind)
        return when (val info = YandexSpecialAudioApi.fileInfo(http, token, trackId, quality, timeStamp, lyricsSignKey())) {
            is ProviderResult.Failure -> info
            is ProviderResult.Success ->
                ProviderResult.Success(ProviderAudio(info.value.url, info.value.codec, info.value.bitrateKbps))
        }
    }

    /** The short-preview metadata of a track. 404 means the service holds no preview for it. */
    fun trailer(token: String, trackId: String): ProviderResult<YandexTrailer> =
        YandexSpecialAudioApi.trailer(http, token, trackId)

    fun parseTrack(o: JSONObject, origin: ProviderAudioOrigin = ProviderAudioOrigin.CATALOG): ProviderTrack? {
        val id = o.idOf("id") ?: return null
        val title = o.optionalString("title") ?: return null
        val artistObjects = o.optJSONArray("artists")?.let { array ->
            (0 until array.length()).mapNotNull { array.optJSONObject(it) }
        }.orEmpty()
        val artists = artistObjects.mapNotNull { it.optionalString("name") }
        val artistRefs = artistObjects.mapNotNull { obj ->
            val name = obj.optionalString("name") ?: return@mapNotNull null
            obj.idOf("id")?.let { ProviderArtistRef(it, name) }
        }
        val firstAlbum = o.optJSONArray("albums")?.optJSONObject(0)
        val album = firstAlbum?.optionalString("title")
        val videoUri = o.optionalString("backgroundVideoUri")
            ?.takeIf { it.startsWith("https://", ignoreCase = true) }
        val videoId = o.idOf("backgroundVideoId")
        val specialFlags = o.optJSONArray("specialAudioResources")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                when (val entry = array.opt(index)) {
                    is String -> entry
                    is JSONObject -> (entry.opt("type") as? String) ?: (entry.opt("name") as? String)
                    else -> null
                }
            }
        }.orEmpty()
        return ProviderTrack(
            trackId = id,
            title = title,
            artists = artists,
            albumTitle = album,
            durationMs = o.optLong("durationMs", 0L),
            coverUrl = coverUrl(o.optionalString("coverUri")),
            isAvailable = o.optBoolean("available", true),
            liked = null,
            artistRefs = artistRefs,
            albumId = firstAlbum?.idOf("id"),
            backgroundVideoUri = videoUri,
            backgroundVideoId = videoId,
            specialAudio = YandexSpecialAudio.fromFlags(specialFlags),
            audioMetadata = parseAudioMetadata(o, origin),
        )
    }

    // Helpers -----------------------------------------------------------------------------------------------------

    private data class LyricsInfo(val link: String, val holder: String?)

    private data class DownloadOption(val bitrateKbps: Int, val url: String, val direct: Boolean)

    /**
     * Sends listening events to `POST /plays?client-now=`, as the official Android client does. Any 2xx answer is
     * success; the body is not read. A non-2xx answer maps to a failure like the other calls. Sent with the official
     * Android client identity and the device header from [yandexDeviceHeader] (#1287 comment 7318596979).
     * Not sent by the app: the DEV switch in YandexPlaysSender is off.
     */
    fun plays(
        token: String,
        events: List<YandexPlayEvent>,
        clientNowMs: Long,
        deviceHeader: String,
    ): ProviderResult<Unit> {
        val now = formatUtcMillis(clientNowMs)
        return try {
            val code = sendPlays(token, events, now, deviceHeader).code
            if (code in 200..299) ProviderResult.Success(Unit)
            else ProviderResult.Failure(YandexAuth.failureForCode(code))
        } catch (e: IOException) {
            ProviderResult.Failure(MusicProviderFailure.Network)
        }
    }

    /**
     * The HTTP status of one `/plays` request, or null when the network failed. For the DEV probe, which shows the answer
     * and no body. Sent exactly as [plays] sends it.
     */
    fun playsStatus(token: String, events: List<YandexPlayEvent>, clientNowMs: Long, deviceHeader: String): Int? =
        try {
            sendPlays(token, events, formatUtcMillis(clientNowMs), deviceHeader).code
        } catch (e: IOException) {
            null
        }

    /**
     * The status and the body of one `/plays` request, for the DEV debug button. The body has the token removed and is
     * capped (see [redactPlaysBody]). Null when the network failed.
     */
    fun playsReport(token: String, events: List<YandexPlayEvent>, clientNowMs: Long, deviceHeader: String): YandexPlaysReport? =
        try {
            val response = sendPlays(token, events, formatUtcMillis(clientNowMs), deviceHeader)
            YandexPlaysReport(response.code, redactPlaysBody(response.body, token))
        } catch (e: IOException) {
            null
        }

    private fun sendPlays(token: String, events: List<YandexPlayEvent>, now: String, deviceHeader: String): YandexResponse {
        val url = YandexConfig.API_BASE + "/plays?client-now=" + encode(now)
        val headers = mapOf(
            "X-Yandex-Music-Client-Now" to now,
            "X-Request-Id" to UUID.randomUUID().toString(),
            "X-Yandex-Music-Device" to deviceHeader,
        )
        return http.postJson(
            url, playsBody(events).toString(), token,
            headers = headers, clientHeader = YandexConfig.PLAYS_CLIENT_HEADER,
        )
    }

    /**
     * One authenticated JSON call. [map] receives the whole response object and returns null when the shape is
     * not what the app expects. A non-2xx status maps to a failure; a network or parse error never throws.
     */
    private fun <T> call(
        token: String,
        path: String,
        query: String? = null,
        form: Map<String, String>? = null,
        json: JSONObject? = null,
        map: (JSONObject) -> T?,
    ): ProviderResult<T> {
        val url = YandexConfig.API_BASE + path + (query?.let { "?$it" } ?: "")
        return try {
            val response = when {
                json != null -> http.postJson(url, json.toString(), token)
                form != null -> http.post(url, form, token)
                else -> http.get(url, token)
            }
            if (response.code !in 200..299) return ProviderResult.Failure(YandexAuth.failureForCode(response.code))
            val value = map(JSONObject(response.body))
                ?: return ProviderResult.Failure(MusicProviderFailure.ServiceChanged)
            ProviderResult.Success(value)
        } catch (e: IOException) {
            ProviderResult.Failure(MusicProviderFailure.Network)
        } catch (e: JSONException) {
            ProviderResult.Failure(MusicProviderFailure.ServiceChanged)
        }
    }

    /** Downloads a helper file (lyrics, download XML) without the token and maps its text. */
    private fun <T> fetchFile(url: String, map: (String) -> T?): ProviderResult<T> = try {
        // A storage host, not the API: the gap between API requests does not apply.
        val response = http.get(url, paced = false)
        if (response.code !in 200..299) {
            ProviderResult.Failure(YandexAuth.failureForCode(response.code))
        } else {
            map(response.body)?.let { ProviderResult.Success(it) }
                ?: ProviderResult.Failure(MusicProviderFailure.ServiceChanged)
        }
    } catch (e: IOException) {
        ProviderResult.Failure(MusicProviderFailure.Network)
    }

    private fun JSONArray.tracks(): List<ProviderTrack> {
        trackCanvasShapeSummary(this)?.let(onCanvasDiagnostics)
        return (0 until length()).mapNotNull { optJSONObject(it)?.let { obj -> parseTrack(obj) } }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
