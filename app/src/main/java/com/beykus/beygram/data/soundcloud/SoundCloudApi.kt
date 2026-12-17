package com.beykus.beygram.data.soundcloud

import android.content.Context
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderAudio
import com.beykus.beygram.data.music.provider.ProviderAudioTransport
import com.beykus.beygram.data.music.provider.ProviderResult
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Client of the public SoundCloud API (api-v2.soundcloud.com). Everything happens anonymously with a `client_id`
 * that the public site HTML carries; there is no sign-in. Only public endpoints are used: search, tracks, playlists,
 * users, related, charts, mixed-selections and system playlists.
 */
internal class SoundCloudApi(
    private val clientIdStore: SoundCloudClientIdStore,
    private val http: SoundCloudHttp = SoundCloudHttp(),
) {
    // Search --------------------------------------------------------------------------------------------------------

    suspend fun searchTracks(query: String, limit: Int = 20, offset: Int = 0): ProviderResult<List<ScTrack>> =
        apiDecode("/search/tracks", mapOf("q" to query, "limit" to limit.toString(), "offset" to offset.toString())) {
            parseTrackArray(JSONObject(it).getJSONArray("collection"))
        }

    // Tracks --------------------------------------------------------------------------------------------------------

    suspend fun track(id: String, trace: SoundCloudHttpTrace = {}): ProviderResult<ScTrackDetails> {
        if (id.isBlank()) return ProviderResult.Failure(MusicProviderFailure.NotFound)
        return apiDecode("/tracks/$id", trace = trace) { parseTrackDetails(JSONObject(it)) }
    }

    suspend fun tracks(ids: List<String>): ProviderResult<List<ScTrack>> {
        val result = ArrayList<ScTrack>(ids.size)
        for (chunk in ids.chunked(TRACKS_BATCH)) {
            when (val batch = apiDecode("/tracks", mapOf("ids" to chunk.joinToString(","))) { parseTrackArray(JSONArray(it)) }) {
                is ProviderResult.Failure -> return batch
                is ProviderResult.Success -> result += batch.value
            }
        }
        return ProviderResult.Success(result)
    }

    suspend fun related(trackId: String, limit: Int = 20, offset: Int = 0): ProviderResult<List<ScTrack>> {
        if (trackId.isBlank()) return ProviderResult.Failure(MusicProviderFailure.NotFound)
        return apiDecode(
            "/tracks/$trackId/related",
            mapOf("limit" to limit.toString(), "offset" to offset.toString()),
        ) {
            val obj = JSONObject(it)
            parseTrackArray(obj.optJSONArray("collection") ?: obj.getJSONArray("tracks"))
        }
    }

    // Playlists -----------------------------------------------------------------------------------------------------

    suspend fun playlist(id: String): ProviderResult<ScPlaylistDetails> {
        if (id.isBlank()) return ProviderResult.Failure(MusicProviderFailure.NotFound)
        return apiDecode("/playlists/$id") { parsePlaylistDetails(JSONObject(it)) }
    }

    /** A system playlist by its URN, for example `soundcloud:system-playlists:trending-by-genre:all-genres`. */
    suspend fun systemPlaylist(urn: String): ProviderResult<ScPlaylistDetails> =
        apiDecode("/system-playlists/$urn") { parsePlaylistDetails(JSONObject(it)) }

    // Users ---------------------------------------------------------------------------------------------------------

    suspend fun userTracks(userId: String, limit: Int = 30): ProviderResult<List<ScTrack>> {
        if (userId.isBlank()) return ProviderResult.Failure(MusicProviderFailure.NotFound)
        return apiDecode("/users/$userId/tracks", mapOf("limit" to limit.toString())) {
            parseTrackArray(JSONObject(it).getJSONArray("collection"))
        }
    }

    // Discover ------------------------------------------------------------------------------------------------------

    suspend fun trending(limit: Int = 30, offset: Int = 0): ProviderResult<List<ScTrack>> =
        apiDecode(
            "/charts",
            mapOf(
                "kind" to "trending",
                "genre" to "soundcloud:genres:all-music",
                "limit" to limit.toString(),
                "offset" to offset.toString(),
            ),
        ) {
            val collection = JSONObject(it).getJSONArray("collection")
            buildList {
                for (i in 0 until collection.length()) {
                    val entry = collection.optJSONObject(i) ?: continue
                    parseTrack(entry.optJSONObject("track") ?: entry)?.let(::add)
                }
            }
        }

    suspend fun mixedSelections(): ProviderResult<List<ScPlaylist>> =
        apiDecode("/mixed-selections") {
            val collection = JSONObject(it).getJSONArray("collection")
            buildList {
                for (i in 0 until collection.length()) {
                    val group = collection.optJSONObject(i) ?: continue
                    val items = group.optJSONObject("items")?.optJSONArray("collection") ?: continue
                    addAll(parsePlaylistArray(items))
                }
            }
        }

    // Streams -------------------------------------------------------------------------------------------------------

    /**
     * Resolves the full streaming URL of a track. Only tracks with `policy == ALLOW` and a non-snipped transcoding are
     * streamed: SNIP and BLOCK tracks have no full stream. Returns the URL of the HLS manifest or the progressive file.
     */
    suspend fun streamUrl(details: ScTrackDetails, trace: SoundCloudHttpTrace = {}): ProviderResult<ProviderAudio> {
        if (!details.track.allowed) return ProviderResult.Failure(MusicProviderFailure.Unavailable, automaticRetryAllowed = false)
        val transcoding = rankedSoundCloudTranscodings(details.transcodings).firstOrNull()
            ?: return ProviderResult.Failure(MusicProviderFailure.Unavailable, automaticRetryAllowed = false)
        if (transcoding.url.toHttpUrlOrNull()?.let { it.isHttps && it.host in API_HOSTS } != true) {
            return ProviderResult.Failure(MusicProviderFailure.ServiceChanged)
        }
        val result = request(trace) { clientId ->
            buildString {
                append(transcoding.url)
                append(if (transcoding.url.contains('?')) '&' else '?')
                append("client_id=").append(clientId)
                if (!details.trackAuthorization.isNullOrBlank() && !transcoding.url.contains("track_authorization=")) {
                    append("&track_authorization=").append(details.trackAuthorization)
                }
            }
        }
        return when (result) {
            is ProviderResult.Failure -> soundCloudRenditionFailure(result)
            is ProviderResult.Success -> decodeSoundCloud(result.value) { body ->
                soundCloudAudioFromTranscoding(transcoding, JSONObject(body).getString("url"))
            }
        }
    }

    // Transport ------------------------------------------------------------------------------------------------------

    private suspend fun <T> apiDecode(
        path: String,
        query: Map<String, String> = emptyMap(),
        trace: SoundCloudHttpTrace = {},
        decode: (String) -> T?,
    ): ProviderResult<T> = when (val result = request(trace) { cid -> buildUrl(path, query + ("client_id" to cid)) }) {
        is ProviderResult.Failure -> result
        is ProviderResult.Success -> decodeSoundCloud(result.value, decode)
    }

    private suspend fun request(trace: SoundCloudHttpTrace, url: (String) -> String): ProviderResult<String> {
        repeat(2) { attempt ->
            val cid = clientIdStore.current()
                ?: return ProviderResult.Failure(MusicProviderFailure.Unavailable, automaticRetryAllowed = false)
            val response = http.getAsync(url(cid), SC_HEADERS)
            trace(soundCloudHttpClass(response?.code))
            if (response != null && response.code in 200..299) return ProviderResult.Success(response.body)
            if (response?.code == 401 && attempt == 0) {
                clientIdStore.invalidate()
            } else {
                return soundCloudRequestFailure(response?.code, response?.retryAfterMs)
            }
        }
        return ProviderResult.Failure(MusicProviderFailure.Unavailable, automaticRetryAllowed = false)
    }

    private fun buildUrl(path: String, query: Map<String, String>): String {
        val builder = okhttp3.HttpUrl.Builder()
            .scheme("https")
            .host("api-v2.soundcloud.com")
        path.split('/').filter { it.isNotEmpty() }.forEach { part -> builder.addPathSegment(part) }
        query.forEach { (name, value) -> builder.addQueryParameter(name, value) }
        return builder.build().toString()
    }

    companion object {
        private const val TRACKS_BATCH = 50
        private val API_HOSTS = setOf("api-v2.soundcloud.com", "api.soundcloud.com")
        internal const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        internal val SC_HEADERS = mapOf(
            "User-Agent" to USER_AGENT,
            "Accept" to "application/json",
        )
    }
}

internal enum class SoundCloudHttpClass {
    Success, Authentication, Missing, RateLimited, ClientError, ServerError, Network, Other,
}

internal typealias SoundCloudHttpTrace = (SoundCloudHttpClass) -> Unit

internal fun soundCloudHttpClass(code: Int?): SoundCloudHttpClass = when (code) {
    null -> SoundCloudHttpClass.Network
    in 200..299 -> SoundCloudHttpClass.Success
    401, 403 -> SoundCloudHttpClass.Authentication
    404, 410 -> SoundCloudHttpClass.Missing
    429 -> SoundCloudHttpClass.RateLimited
    in 400..499 -> SoundCloudHttpClass.ClientError
    in 500..599 -> SoundCloudHttpClass.ServerError
    else -> SoundCloudHttpClass.Other
}

internal fun soundCloudHttpFailure(code: Int?): MusicProviderFailure = when (soundCloudHttpClass(code)) {
    SoundCloudHttpClass.Network -> MusicProviderFailure.Network
    SoundCloudHttpClass.Missing -> MusicProviderFailure.NotFound
    SoundCloudHttpClass.RateLimited -> MusicProviderFailure.RateLimited
    SoundCloudHttpClass.Authentication, SoundCloudHttpClass.ServerError -> MusicProviderFailure.Unavailable
    else -> if (code == 408 || code == 425) MusicProviderFailure.Network else MusicProviderFailure.ServiceChanged
}

/** The track exists (its metadata already resolved); a missing selected rendition is not a track-level 404. */
internal fun soundCloudRenditionFailure(failure: ProviderResult.Failure): ProviderResult.Failure =
    if (failure.failure == MusicProviderFailure.NotFound) {
        failure.copy(failure = MusicProviderFailure.Unavailable, automaticRetryAllowed = false)
    } else failure

/** A final auth error must not re-enter the whole playback resolver (and its legacy per-request 401 recheck). */
internal fun soundCloudRequestFailure(code: Int?, retryAfterMs: Long? = null): ProviderResult.Failure =
    ProviderResult.Failure(
        failure = soundCloudHttpFailure(code),
        retryAfterMs = retryAfterMs.takeIf { code == 429 },
        automaticRetryAllowed = code != 401 && code != 403 && code != 429,
    )

private inline fun <T> decodeSoundCloud(body: String, decode: (String) -> T?): ProviderResult<T> =
    runCatching { decode(body) }.getOrNull()?.let { ProviderResult.Success(it) }
        ?: ProviderResult.Failure(MusicProviderFailure.ServiceChanged)

internal fun soundCloudAudioFromTranscoding(transcoding: ScTranscoding, url: String): ProviderAudio? {
    val resolved = url.toHttpUrlOrNull()?.takeIf(::isSoundCloudMediaUrl) ?: return null
    val hls = when (transcoding.protocol) {
        "hls" -> true
        "progressive" -> false
        else -> return null
    }
    val codec = if (transcoding.mimeType?.startsWith("audio/mpeg") == true ||
        transcoding.preset.startsWith("mp3")) "mp3" else "aac"
    return ProviderAudio(
        url = resolved.toString(),
        codec = codec,
        bitrateKbps = transcoding.bitrateKbps,
        transport = if (hls) ProviderAudioTransport.Hls else ProviderAudioTransport.Progressive,
        mimeType = if (hls) "application/x-mpegURL" else if (codec == "mp3") "audio/mpeg" else "audio/mp4",
    )
}

/** One HTTP answer. The body is never logged. */
internal class SoundCloudResponse(val code: Int, val body: String, val retryAfterMs: Long? = null)

/** Small blocking HTTP layer for SoundCloud. Uses the normal network route of the device. */
internal class SoundCloudHttp(
    private val userAgent: String? = null,
    private val client: OkHttpClient = defaultClient,
) {
    suspend fun getAsync(url: String, headers: Map<String, String>): SoundCloudResponse? =
        suspendCancellableCoroutine { continuation ->
            val call = try {
                client.newCall(request(url, headers))
            } catch (_: IllegalArgumentException) {
                continuation.resume(null)
                return@suspendCancellableCoroutine
            }
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resume(null)
                }
                override fun onResponse(call: Call, response: Response) {
                    val answer = try {
                        response.use { it.soundCloudResponse() }
                    } catch (_: IOException) {
                        null
                    }
                    continuation.resume(answer)
                }
            })
        }

    private fun request(url: String, headers: Map<String, String>): Request {
        val builder = Request.Builder().url(url)
        if (userAgent != null) builder.header("User-Agent", userAgent)
        headers.forEach { (name, value) -> builder.header(name, value) }
        return builder.build()
    }

    private fun Response.soundCloudResponse(): SoundCloudResponse = SoundCloudResponse(
        code,
        if (isSuccessful) body?.string().orEmpty() else "",
        if (code == 429) soundCloudRetryAfterMs(header("Retry-After")) else null,
    )

    fun get(url: String, headers: Map<String, String> = emptyMap()): SoundCloudResponse? = try {
        val builder = Request.Builder().url(url)
        if (userAgent != null) builder.header("User-Agent", userAgent)
        headers.forEach { (name, value) -> builder.header(name, value) }
        client.newCall(builder.build()).execute().use { response ->
            val body = response.body?.byteStream()?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            SoundCloudResponse(response.code, body)
        }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private companion object {
        val defaultClient: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }
}

/**
 * Holds the public `client_id` of SoundCloud. It lives for 12 hours in private preferences; on a missing value or an
 * outdated one it is read from the HTML of the public site. The site resets TLS on the bare host from some networks,
 * so the request goes to `www.soundcloud.com` with `Host: soundcloud.com`, which serves the same page.
 */
internal class SoundCloudClientIdStore(
    context: Context?,
    private val http: SoundCloudHttp = SoundCloudHttp(),
    private val now: () -> Long = { System.currentTimeMillis() },
) {
    private val prefs = context?.applicationContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Volatile
    private var cached: String? = null

    @Volatile
    private var cachedAt = 0L

    @Synchronized
    fun current(): String? {
        val time = now()
        val memory = cached
        if (!memory.isNullOrBlank() && time - cachedAt < TTL_MS) return memory
        val storedId = prefs?.getString(KEY_ID, null)
        val storedAt = prefs?.getLong(KEY_AT, 0L) ?: 0L
        if (!storedId.isNullOrBlank() && time - storedAt in 0 until TTL_MS) {
            cached = storedId
            cachedAt = storedAt
            return storedId
        }
        val fetched = fetchClientId()
            ?: storedId?.takeIf { time - storedAt < TTL_MS }
            ?: FALLBACK_CLIENT_ID
        if (fetched != null) {
            cached = fetched
            cachedAt = time
            prefs?.edit()?.putString(KEY_ID, fetched)?.putLong(KEY_AT, time)?.apply()
        }
        return fetched
    }

    @Synchronized
    fun invalidate() {
        cached = null
        cachedAt = 0L
        prefs?.edit()?.remove(KEY_ID)?.remove(KEY_AT)?.apply()
    }

    private fun fetchClientId(): String? {
        val headers = mapOf(
            "Host" to "soundcloud.com",
            "User-Agent" to SoundCloudApi.USER_AGENT,
            "Accept" to "text/html,application/xhtml+xml",
            "Accept-Language" to "en-US,en;q=0.9",
        )
        val response = http.get("https://www.soundcloud.com/", headers) ?: return null
        if (response.code !in 200..299) return null
        return CLIENT_ID_REGEX.find(response.body)?.groupValues?.getOrNull(1)
    }

    internal companion object {
        private const val PREFS = "beygram_soundcloud"
        private const val KEY_ID = "client_id"
        private const val KEY_AT = "client_id_at"
        private const val TTL_MS = 12 * 60 * 60 * 1000L
        const val FALLBACK_CLIENT_ID = "QhVEWrrJKvW4uSU5u5EoI0FTXYUGzy5k"
        val CLIENT_ID_REGEX = Regex(
            "\"hydratable\"\\s*:\\s*\"apiClient\"\\s*,\\s*\"data\"\\s*:\\s*\\{\\s*\"id\"\\s*:\\s*\"([^\"]+)\""
        )
    }
}

// Models and parsers -------------------------------------------------------------------------------------------------

/** A track returned by SoundCloud. Fields that only `/tracks/{id}` returns are null/empty for list results. */
internal data class ScTrack(
    val id: Long,
    val title: String,
    val artist: String,
    val artistId: String?,
    val durationMs: Long,
    val artworkUrl: String?,
    val permalinkUrl: String?,
    val genre: String?,
    val policy: String,
    val streamable: Boolean,
    val state: String?,
    val albumTitle: String?,
    /** True when the track has a full (non-snipped) stream available. */
    val hasFullStream: Boolean,
) {
    val allowed: Boolean
        get() = policy.equals("ALLOW", ignoreCase = true) &&
            streamable &&
            hasFullStream &&
            (state == null || state.isBlank() || state.equals("finished", ignoreCase = true))
}

internal data class ScTranscoding(
    val url: String,
    val preset: String,
    val protocol: String,
    val snipped: Boolean,
    val bitrateKbps: Int,
    val mimeType: String?,
)

internal data class ScTrackDetails(
    val track: ScTrack,
    val transcodings: List<ScTranscoding>,
    val trackAuthorization: String?,
)

internal data class ScPlaylist(
    val id: Long,
    val title: String,
    val trackCount: Int,
    val artworkUrl: String?,
    val permalinkUrl: String?,
    val ownerName: String?,
    val isSystem: Boolean,
    val urn: String? = null,
)

internal data class ScPlaylistDetails(
    val playlist: ScPlaylist,
    val tracks: List<ScTrack>,
    /** Track ids that the playlist body listed without a full object; the provider loads them via `/tracks?ids=`. */
    val missingIds: List<String> = emptyList(),
)

internal fun scArtwork(url: String?): String? {
    val raw = url?.takeIf { it.isNotBlank() } ?: return null
    return raw.replace("-large.", "-t200x200.")
}

internal fun parseTrack(obj: JSONObject): ScTrack? {
    val id = obj.optLong("id", 0L)
    if (id <= 0L) return null
    val user = obj.optJSONObject("user")
    val publisher = obj.optJSONObject("publisher_metadata")
    val author = publisher?.optString("artist")?.takeIf { it.isNotBlank() }
        ?: user?.optString("username")?.takeIf { it.isNotBlank() }
        ?: obj.optString("user_id").takeIf { it.isNotBlank() }?.let { "SoundCloud" }
        ?: "SoundCloud"
    val duration = obj.optLong("duration", 0L).coerceAtLeast(0L)
    val fullDuration = obj.optLong("full_duration", 0L).takeIf { it > 0L } ?: duration
    val media = obj.optJSONObject("media")
    val transcodingsArray = media?.optJSONArray("transcodings") ?: obj.optJSONArray("transcodings")
    val hasFullStream = if (transcodingsArray != null) {
        var found = false
        for (i in 0 until transcodingsArray.length()) {
            val t = transcodingsArray.optJSONObject(i) ?: continue
            val format = t.optJSONObject("format")
            val protocol = format?.optString("protocol")?.lowercase().orEmpty()
            val url = t.optString("url")
            val preset = t.optString("preset")
            if (!t.optBoolean("snipped", false) &&
                !url.contains("/preview") &&
                preset != "abr_sq" &&
                (protocol == "hls" || protocol == "progressive")
            ) {
                found = true
                break
            }
        }
        found
    } else {
        // Search, related and chart results carry no media: policy ALLOW means a full stream is expected.
        obj.optString("policy", "ALLOW").equals("ALLOW", ignoreCase = true)
    }
    val artwork = scArtwork(obj.optString("artwork_url").takeIf { it.isNotBlank() }) ?: scArtwork(user?.optString("avatar_url"))
    val state = obj.optString("state").takeIf { it.isNotBlank() }
    return ScTrack(
        id = id,
        title = obj.optString("title").ifBlank { "SoundCloud" },
        artist = author,
        artistId = user?.optLong("id", 0L)?.takeIf { it > 0L }?.toString(),
        // A SNIP track reports duration 30 s and full_duration the real length; it is not playable in full anyway.
        durationMs = fullDuration,
        artworkUrl = artwork,
        permalinkUrl = obj.optString("permalink_url").takeIf { it.isNotBlank() },
        genre = obj.optString("genre").takeIf { it.isNotBlank() },
        policy = obj.optString("policy", "ALLOW").ifBlank { "ALLOW" },
        streamable = obj.optBoolean("streamable", true),
        state = state,
        albumTitle = publisher?.optString("album_title")?.takeIf { it.isNotBlank() },
        hasFullStream = hasFullStream,
    )
}

internal fun parseTrackDetails(obj: JSONObject): ScTrackDetails? {
    val track = parseTrack(obj) ?: return null
    val list = ArrayList<ScTranscoding>()
    val array = obj.optJSONObject("media")?.optJSONArray("transcodings") ?: obj.optJSONArray("transcodings")
    if (array != null) {
        for (i in 0 until array.length()) {
            val t = array.optJSONObject(i) ?: continue
            val url = t.optString("url")
            if (url.isBlank()) continue
            val format = t.optJSONObject("format")
            val protocol = format?.optString("protocol")?.lowercase().orEmpty()
            val preset = t.optString("preset")
            val bitrate = transcodingBitrate(preset, t.optString("quality"))
            list += ScTranscoding(
                url = url,
                preset = preset,
                protocol = protocol,
                snipped = t.optBoolean("snipped", false),
                bitrateKbps = bitrate,
                mimeType = format?.optString("mime_type")?.takeIf { it.isNotBlank() },
            )
        }
    }
    val auth = obj.optString("track_authorization").takeIf { it.isNotBlank() }
        ?: array?.optJSONObject(0)?.optString("track_authorization")?.takeIf { it.isNotBlank() }
    return ScTrackDetails(track, list, auth)
}

private fun transcodingBitrate(preset: String, quality: String): Int = when {
    preset.contains("160") -> 160
    preset.contains("96") -> 96
    preset.contains("1_0") -> 128
    preset.contains("0_0") -> 128
    quality.equals("sq", ignoreCase = true) -> 160
    else -> 96
}

private val PRESET_ORDER = listOf("aac_160k", "aac_96k", "aac_1_0", "mp3_1_0", "mp3_0_0")

internal fun rankedSoundCloudTranscodings(list: List<ScTranscoding>): List<ScTranscoding> =
    list.filter { t ->
        !t.snipped && t.preset != "abr_sq" && !t.url.contains("/preview") &&
            (t.protocol == "hls" || t.protocol == "progressive")
    }.sortedWith(compareBy(
        { it.protocol != "hls" },
        { PRESET_ORDER.indexOf(it.preset).let { rank -> if (rank < 0) PRESET_ORDER.size else rank } },
    ))

internal fun parseTrackArray(array: JSONArray?): List<ScTrack> {
    if (array == null) return emptyList()
    val result = ArrayList<ScTrack>(array.length())
    for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        if (obj.optString("kind") == "track" || obj.has("title")) {
            parseTrack(obj)?.let(result::add)
        }
    }
    return result
}

internal fun parsePlaylist(obj: JSONObject): ScPlaylist? {
    val id = obj.optLong("id", 0L)
    if (id <= 0L) return null
    val tracksArray = obj.optJSONArray("tracks")
    val trackCount = obj.optInt("track_count", tracksArray?.length() ?: 0)
    return ScPlaylist(
        id = id,
        title = obj.optString("title").ifBlank { "SoundCloud" },
        trackCount = trackCount,
        artworkUrl = scArtwork(obj.optString("artwork_url").takeIf { it.isNotBlank() }),
        permalinkUrl = obj.optString("permalink_url").takeIf { it.isNotBlank() },
        ownerName = obj.optJSONObject("user")?.optString("username")?.takeIf { it.isNotBlank() },
        isSystem = obj.optString("kind") == "system-playlist",
        urn = obj.optString("urn").takeIf { it.isNotBlank() },
    )
}

internal fun parsePlaylistArray(array: JSONArray?): List<ScPlaylist> {
    if (array == null) return emptyList()
    val result = ArrayList<ScPlaylist>(array.length())
    for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        parsePlaylist(obj)?.let(result::add)
    }
    return result
}

internal fun parsePlaylistDetails(obj: JSONObject): ScPlaylistDetails? {
    val playlist = parsePlaylist(obj) ?: return null
    val tracks = ArrayList<ScTrack>()
    val array = obj.optJSONArray("tracks")
    val missingIds = ArrayList<String>()
    if (array != null) {
        for (i in 0 until array.length()) {
            when {
                array.isNull(i) -> continue
                array.opt(i) is Number -> missingIds += array.optLong(i).toString()
                else -> {
                    val entry = array.optJSONObject(i) ?: continue
                    val candidate = entry.optJSONObject("track") ?: entry
                    // System playlists list stubs `{id, kind, policy}` without a title or media: load them by id.
                    if (candidate.optString("title").isBlank()) {
                        val stubId = entry.optLong("id", 0L)
                        if (stubId > 0L) missingIds += stubId.toString()
                        continue
                    }
                    val parsed = parseTrack(candidate)
                    if (parsed != null) {
                        tracks += parsed
                    } else {
                        val fallbackId = entry.optLong("id", 0L)
                        if (fallbackId > 0L) missingIds += fallbackId.toString()
                    }
                }
            }
        }
    }
    return ScPlaylistDetails(playlist, tracks, missingIds)
}
