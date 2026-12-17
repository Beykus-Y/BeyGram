package com.beykus.beygram.data.soundcloud

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Client of the public SoundCloud API (api-v2.soundcloud.com). Everything happens anonymously with a `client_id`
 * that the public site HTML carries; there is no sign-in. Only public endpoints are used: search, tracks, playlists,
 * users, related, charts, mixed-selections and system playlists.
 */
internal class SoundCloudApi(
    private val clientIdStore: SoundCloudClientIdStore,
    private val http: SoundCloudHttp = SoundCloudHttp(),
) {
    fun currentClientId(): String? = clientIdStore.current()

    fun invalidateClientId() = clientIdStore.invalidate()

    // Search --------------------------------------------------------------------------------------------------------

    fun searchTracks(query: String, limit: Int = 20, offset: Int = 0): List<ScTrack> {
        val body = apiGet("/search/tracks", mapOf("q" to query, "limit" to limit.toString(), "offset" to offset.toString()))
            ?: return emptyList()
        return parseTrackArray(JSONObject(body).optJSONArray("collection"))
    }

    // Tracks --------------------------------------------------------------------------------------------------------

    fun track(id: String): ScTrackDetails? {
        val body = apiGet("/tracks/${id.ifBlank { return null }}") ?: return null
        return runCatching { parseTrackDetails(JSONObject(body)) }.getOrNull()
    }

    fun tracks(ids: List<String>): List<ScTrack> {
        if (ids.isEmpty()) return emptyList()
        val result = ArrayList<ScTrack>(ids.size)
        ids.chunked(TRACKS_BATCH).forEach { chunk ->
            val body = apiGet("/tracks", mapOf("ids" to chunk.joinToString(","))) ?: return@forEach
            val array = runCatching { JSONArray(body) }.getOrNull() ?: return@forEach
            for (i in 0 until array.length()) {
                array.optJSONObject(i)?.let { obj -> parseTrack(obj)?.let(result::add) }
            }
        }
        return result
    }

    fun related(trackId: String, limit: Int = 20, offset: Int = 0): List<ScTrack> {
        val body = apiGet(
            "/tracks/${trackId.ifBlank { return emptyList() }}/related",
            mapOf("limit" to limit.toString(), "offset" to offset.toString()),
        ) ?: return emptyList()
        return runCatching {
            parseTrackArray(JSONObject(body).optJSONArray("collection") ?: JSONObject(body).optJSONArray("tracks"))
        }.getOrDefault(emptyList())
    }

    // Playlists -----------------------------------------------------------------------------------------------------

    fun playlist(id: String): ScPlaylistDetails? {
        val body = apiGet("/playlists/${id.ifBlank { return null }}") ?: return null
        return runCatching { parsePlaylistDetails(JSONObject(body)) }.getOrNull()
    }

    /** A system playlist by its URN, for example `soundcloud:system-playlists:trending-by-genre:all-genres`. */
    fun systemPlaylist(urn: String): ScPlaylistDetails? {
        val body = apiGet("/system-playlists/$urn") ?: return null
        return runCatching { parsePlaylistDetails(JSONObject(body)) }.getOrNull()
    }

    // Users ---------------------------------------------------------------------------------------------------------

    fun userTracks(userId: String, limit: Int = 30): List<ScTrack> {
        val body = apiGet("/users/${userId.ifBlank { return emptyList() }}/tracks", mapOf("limit" to limit.toString()))
            ?: return emptyList()
        return runCatching { parseTrackArray(JSONObject(body).optJSONArray("collection")) }
            .getOrDefault(emptyList())
    }

    fun userPlaylists(userId: String, limit: Int = 20): List<ScPlaylist> {
        val body = apiGet("/users/${userId.ifBlank { return emptyList() }}/playlists", mapOf("limit" to limit.toString()))
            ?: return emptyList()
        return runCatching { parsePlaylistArray(JSONObject(body).optJSONArray("collection")) }
            .getOrDefault(emptyList())
    }

    // Discover ------------------------------------------------------------------------------------------------------

    fun trending(limit: Int = 30, offset: Int = 0): List<ScTrack> {
        val body = apiGet(
            "/charts",
            mapOf(
                "kind" to "trending",
                "genre" to "soundcloud:genres:all-music",
                "limit" to limit.toString(),
                "offset" to offset.toString(),
            ),
        ) ?: return emptyList()
        val collection = runCatching { JSONObject(body).optJSONArray("collection") }.getOrNull() ?: return emptyList()
        val result = ArrayList<ScTrack>()
        for (i in 0 until collection.length()) {
            val entry = collection.optJSONObject(i) ?: continue
            val track = entry.optJSONObject("track") ?: entry
            parseTrack(track)?.let(result::add)
        }
        return result
    }

    fun mixedSelections(): List<ScPlaylist> {
        val body = apiGet("/mixed-selections") ?: return emptyList()
        val collection = runCatching { JSONObject(body).optJSONArray("collection") }.getOrNull() ?: return emptyList()
        val result = ArrayList<ScPlaylist>()
        for (i in 0 until collection.length()) {
            val group = collection.optJSONObject(i) ?: continue
            val items = group.optJSONObject("items")?.optJSONArray("collection") ?: continue
            parsePlaylistArray(items).forEach(result::add)
        }
        return result
    }

    // Streams -------------------------------------------------------------------------------------------------------

    /**
     * Resolves the full streaming URL of a track. Only tracks with `policy == ALLOW` and a non-snipped transcoding are
     * streamed: SNIP and BLOCK tracks have no full stream. Returns the URL of the HLS manifest or the progressive file.
     */
    fun streamUrl(details: ScTrackDetails): ScStream? {
        if (!details.track.allowed) return null
        val transcoding = pickTranscoding(details.transcodings) ?: return null
        var refreshed = false
        while (true) {
            val cid = currentClientId() ?: return null
            val url = buildString {
                append(transcoding.url)
                append(if (transcoding.url.contains('?')) '&' else '?')
                append("client_id=").append(cid)
                if (!details.trackAuthorization.isNullOrBlank() && !transcoding.url.contains("track_authorization=")) {
                    append("&track_authorization=").append(details.trackAuthorization)
                }
            }
            val response = http.get(url, SC_HEADERS) ?: return null
            if (response.code == 401 && !refreshed) {
                // An outdated client_id answers 401: refresh it once, like the other API calls do.
                refreshed = true
                invalidateClientId()
                continue
            }
            if (response.code !in 200..299) return null
            val resolved = runCatching { JSONObject(response.body).optString("url") }
                .getOrNull()?.takeIf { it.isNotBlank() } ?: return null
            val isHls = resolved.substringBefore('?').endsWith(".m3u8", ignoreCase = true) ||
                transcoding.protocol.equals("hls", ignoreCase = true)
            val codec = if (isHls) "aac" else if (transcoding.preset.startsWith("mp3")) "mp3" else "aac"
            return ScStream(url = resolved, codec = codec, bitrateKbps = transcoding.bitrateKbps, isHls = isHls)
        }
    }

    // Resolution of URLs ----------------------------------------------------------------------------------------------

    /** Resolves a SoundCloud web URL to the kind of object behind it (track, playlist, user). */
    fun resolve(url: String): ScResolved? {
        val body = apiGet("/resolve", mapOf("url" to url)) ?: return null
        val obj = runCatching { JSONObject(body) }.getOrNull() ?: return null
        return when (val kind = obj.optString("kind")) {
            "track" -> parseTrack(obj)?.let { ScResolved.Track(it) }
            "playlist" -> parsePlaylistDetails(obj)?.let { ScResolved.Playlist(it) }
            "user" -> ScResolved.User(
                id = obj.optLong("id").toString(),
                username = obj.optString("username"),
                permalinkUrl = obj.optString("permalink_url").takeIf { it.isNotBlank() },
            )
            else -> if (kind.isNotBlank()) null else null
        }
    }

    // Transport ------------------------------------------------------------------------------------------------------

    private fun apiGet(path: String, query: Map<String, String> = emptyMap()): String? {
        var refreshed = false
        while (true) {
            val cid = currentClientId() ?: return null
            val url = buildUrl(path, query + ("client_id" to cid))
            val response = http.get(url, SC_HEADERS) ?: return null
            if (response.code in 200..299) return response.body
            if (response.code == 401 || response.code == 404) {
                // An outdated client_id answers 401; refresh it once. A real 404 is returned as null.
                if (!refreshed && response.code == 401) {
                    refreshed = true
                    invalidateClientId()
                    continue
                }
            }
            return null
        }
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
        internal const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        internal val SC_HEADERS = mapOf(
            "User-Agent" to USER_AGENT,
            "Accept" to "application/json",
        )
    }
}

/** One HTTP answer. The body is never logged. */
internal class SoundCloudResponse(val code: Int, val body: String)

/** Small blocking HTTP layer for SoundCloud. Uses the normal network route of the device. */
internal class SoundCloudHttp(
    private val userAgent: String? = null,
    private val client: OkHttpClient = defaultClient,
) {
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
)

internal data class ScTrackDetails(
    val track: ScTrack,
    val transcodings: List<ScTranscoding>,
    val trackAuthorization: String?,
)

internal data class ScStream(val url: String, val codec: String, val bitrateKbps: Int, val isHls: Boolean)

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

internal sealed interface ScResolved {
    data class Track(val track: ScTrack) : ScResolved
    data class Playlist(val playlist: ScPlaylistDetails) : ScResolved
    data class User(val id: String, val username: String, val permalinkUrl: String?) : ScResolved
}

internal fun scArtwork(url: String?): String? {
    val raw = url?.takeIf { it.isNotBlank() } ?: return null
    return raw.replace("-large.", "-t500x500.")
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
    val array = obj.optJSONObject("media")?.optJSONArray("transcodings")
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

internal fun pickTranscoding(list: List<ScTranscoding>): ScTranscoding? {
    val usable = list.filter { t ->
        !t.snipped && t.preset != "abr_sq" && !t.url.contains("/preview") &&
            (t.protocol == "hls" || t.protocol == "progressive")
    }
    if (usable.isEmpty()) return null
    // Progressive is simpler to download, so it wins when the same track offers both.
    val progressive = usable.filter { it.protocol == "progressive" }
    val hls = usable.filter { it.protocol == "hls" }
    fun rank(t: ScTranscoding): Int = PRESET_ORDER.indexOf(t.preset).let { if (it < 0) PRESET_ORDER.size else it }
    return (progressive.ifEmpty { hls }).minByOrNull(::rank)
}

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
