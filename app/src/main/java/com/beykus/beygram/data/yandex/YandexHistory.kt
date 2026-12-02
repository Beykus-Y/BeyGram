package com.beykus.beygram.data.yandex

import com.beykus.beygram.data.music.provider.ProviderTrack
import org.json.JSONArray
import org.json.JSONObject

/** Source category of a listening history group returned by `/music-history`. */
internal enum class YandexHistoryContextKind {
    WAVE,
    ALBUM,
    PLAYLIST,
    ARTIST,
    OTHER,
}

/** One listening context (e.g., an album, playlist, artist, or wave) and the tracks played in it on a day. */
internal data class YandexHistoryGroup(
    val kind: YandexHistoryContextKind,
    val target: String,
    val title: String,
    val subtitle: String?,
    val coverUrl: String?,
    val tracks: List<ProviderTrack>,
)

/** One day (`YYYY-MM-DD`) in the user's listening history. */
internal data class YandexHistoryDay(
    val date: String,
    val groups: List<YandexHistoryGroup>,
)

internal const val YANDEX_HISTORY_MAX_TRACKS = 200

private fun historyItemKey(item: JSONObject): String {
    val type = item.optionalString("type").orEmpty()
    val itemId = item.optJSONObject("data")?.opt("itemId")?.toString().orEmpty()
    return "$type:$itemId"
}

/**
 * Collects unique `{type, data: {itemId}}` descriptors for tracks/contexts that lack `data.fullModel` in the
 * initial `/music-history` payload, capped at [maxTracks] tracks total so memory and network stay bounded.
 */
internal fun collectMissingHistoryItems(root: JSONObject, maxTracks: Int = YANDEX_HISTORY_MAX_TRACKS): List<JSONObject> {
    val result = root.result()
    val tabs = result.optJSONArray("historyTabs") ?: return emptyList()
    val seen = HashSet<String>()
    val missing = mutableListOf<JSONObject>()
    var remaining = maxTracks.coerceAtLeast(0)

    fun maybeAdd(node: JSONObject?) {
        if (node == null) return
        val data = node.optJSONObject("data") ?: return
        if (data.optJSONObject("fullModel") != null) return
        val type = node.optionalString("type") ?: return
        val itemId = data.opt("itemId") ?: return
        if (itemId == JSONObject.NULL) return
        val key = historyItemKey(node)
        if (seen.add(key)) {
            missing += JSONObject().apply {
                put("type", type)
                put("data", JSONObject().put("itemId", itemId))
            }
        }
    }

    for (t in 0 until tabs.length()) {
        if (remaining <= 0) break
        val tab = tabs.optJSONObject(t) ?: continue
        val items = tab.optJSONArray("items") ?: continue
        for (i in 0 until items.length()) {
            if (remaining <= 0) break
            val item = items.optJSONObject(i) ?: continue
            maybeAdd(item.optJSONObject("context"))
            val tracks = item.optJSONArray("tracks") ?: continue
            val takeCount = minOf(tracks.length(), remaining)
            for (k in 0 until takeCount) {
                maybeAdd(tracks.optJSONObject(k))
            }
            remaining -= takeCount
        }
    }
    return missing
}

/** Merges resolved `fullModel` objects from `POST /music-history/items` into the in-memory `/music-history` tree. */
internal fun mergeHistoryFullModels(root: JSONObject, resolvedRoot: JSONObject) {
    val resolvedItems = resolvedRoot.result().optJSONArray("items") ?: return
    val models = HashMap<String, JSONObject>()
    for (i in 0 until resolvedItems.length()) {
        val item = resolvedItems.optJSONObject(i) ?: continue
        val fullModel = item.optJSONObject("data")?.optJSONObject("fullModel") ?: continue
        models[historyItemKey(item)] = fullModel
    }
    if (models.isEmpty()) return

    val tabs = root.result().optJSONArray("historyTabs") ?: return
    fun patch(node: JSONObject?) {
        if (node == null) return
        val data = node.optJSONObject("data") ?: return
        if (data.optJSONObject("fullModel") != null) return
        models[historyItemKey(node)]?.let { data.put("fullModel", it) }
    }
    for (t in 0 until tabs.length()) {
        val tab = tabs.optJSONObject(t) ?: continue
        val items = tab.optJSONArray("items") ?: continue
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            patch(item.optJSONObject("context"))
            val tracks = item.optJSONArray("tracks") ?: continue
            for (k in 0 until tracks.length()) {
                patch(tracks.optJSONObject(k))
            }
        }
    }
}

/**
 * Parses `/music-history` (`historyTabs[].{date, items[].{context, tracks}}`), capping total tracks at [maxTracks].
 * Cross-checked against `yamusic-rs/src/history.rs` (`GET /music-history?fullModelsCount=50`); not live-verified.
 */
internal fun parseMusicHistory(
    root: JSONObject,
    maxTracks: Int = YANDEX_HISTORY_MAX_TRACKS,
    trackParser: (JSONObject) -> ProviderTrack?,
): List<YandexHistoryDay>? {
    val result = root.result()
    val tabs = result.optJSONArray("historyTabs") ?: return null
    var remaining = maxTracks.coerceAtLeast(0)
    val days = mutableListOf<YandexHistoryDay>()

    for (t in 0 until tabs.length()) {
        if (remaining <= 0) break
        val tab = tabs.optJSONObject(t) ?: continue
        val date = tab.optionalString("date") ?: continue
        val items = tab.optJSONArray("items") ?: continue
        val groups = mutableListOf<YandexHistoryGroup>()

        for (i in 0 until items.length()) {
            if (remaining <= 0) break
            val item = items.optJSONObject(i) ?: continue
            val rawTracks = item.optJSONArray("tracks") ?: JSONArray()
            val tracks = mutableListOf<ProviderTrack>()
            for (k in 0 until rawTracks.length()) {
                if (remaining <= 0) break
                val model = rawTracks.optJSONObject(k)?.optJSONObject("data")?.optJSONObject("fullModel") ?: continue
                val parsed = trackParser(model) ?: continue
                tracks += parsed
                remaining -= 1
            }
            if (tracks.isEmpty()) continue
            groups += parseHistoryGroup(item.optJSONObject("context"), tracks)
        }
        if (groups.isNotEmpty()) {
            days += YandexHistoryDay(date = date, groups = groups)
        }
    }
    return days
}

private fun parseHistoryGroup(context: JSONObject?, tracks: List<ProviderTrack>): YandexHistoryGroup {
    val type = context?.optionalString("type")
    val data = context?.optJSONObject("data")
    val fullModel = data?.optJSONObject("fullModel")

    return when (type) {
        "wave" -> {
            val wave = fullModel?.optJSONObject("wave")
            val firstSeed = data?.optJSONObject("itemId")?.optJSONArray("seeds")?.optString(0)?.takeIf { it.isNotBlank() }
                ?: YandexWave.MY_WAVE_SEED
            val title = wave?.optionalString("title") ?: wave?.optionalString("header") ?: ""
            val subtitle = wave?.optionalString("header")?.takeIf { it != title }
            val cover = coverUrl(fullModel?.optionalString("simpleWaveForegroundImageUrl"))
            YandexHistoryGroup(YandexHistoryContextKind.WAVE, firstSeed, title, subtitle, cover, tracks)
        }
        "album" -> {
            val album = fullModel?.optJSONObject("album")
            val id = album?.idOf("id").orEmpty()
            val title = album?.optionalString("title").orEmpty()
            val cover = coverUrl(album?.optionalString("coverUri"))
            val artists = fullModel?.optJSONArray("artists")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optionalString("name") }.joinToString(", ").takeIf { it.isNotBlank() }
            }
            YandexHistoryGroup(YandexHistoryContextKind.ALBUM, if (id.isNotBlank()) "album:$id" else "", title, artists, cover, tracks)
        }
        "playlist" -> {
            val playlist = fullModel?.optJSONObject("playlist")
            val uid = playlist?.idOf("uid").orEmpty()
            val kind = playlist?.idOf("kind").orEmpty()
            val title = playlist?.optionalString("title").orEmpty()
            val cover = coverUrl(playlist?.optJSONObject("cover")?.optionalString("uri"))
            YandexHistoryGroup(
                YandexHistoryContextKind.PLAYLIST,
                if (uid.isNotBlank() && kind.isNotBlank()) "playlist:$uid:$kind" else "",
                title,
                null,
                cover,
                tracks,
            )
        }
        "artist" -> {
            val artist = fullModel?.optJSONObject("artist")
            val id = artist?.idOf("id").orEmpty()
            val title = artist?.optionalString("name").orEmpty()
            val cover = coverUrl(artist?.optJSONObject("cover")?.optionalString("uri"))
            YandexHistoryGroup(YandexHistoryContextKind.ARTIST, if (id.isNotBlank()) "artist:$id" else "", title, null, cover, tracks)
        }
        else -> YandexHistoryGroup(YandexHistoryContextKind.OTHER, "", "", null, null, tracks)
    }
}

/** Bounded per-account LRU cache of listening history. */
internal class YandexHistoryCache(private val maxAccounts: Int = MAX_ACCOUNTS) {
    private val entries = object : LinkedHashMap<String, List<YandexHistoryDay>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<YandexHistoryDay>>?): Boolean =
            size > maxAccounts
    }

    @Synchronized
    fun get(uid: String): List<YandexHistoryDay>? = entries[uid]

    @Synchronized
    fun put(uid: String, days: List<YandexHistoryDay>) {
        entries[uid] = days
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }

    companion object {
        const val MAX_ACCOUNTS = 4
    }
}
