package com.beykus.beygram.data.yandex

import org.json.JSONObject

/** One credit entry from `GET /tracks/{id}/credits`: [role] (`title`) and [name] (`value`). */
internal data class YandexTrackCredit(val role: String, val name: String)

/** Extended catalog-only metadata for a track: credits and release/editorial description. */
internal data class YandexTrackDetails(
    val trackId: String,
    val credits: List<YandexTrackCredit>,
    val description: String?,
)

/** Parses `GET /tracks/{id}/credits` (`credits: [{title, value}]`). */
internal fun parseTrackCredits(root: JSONObject): List<YandexTrackCredit> {
    val array = root.result().optJSONArray("credits") ?: return emptyList()
    return (0 until array.length()).mapNotNull { i ->
        val obj = array.optJSONObject(i) ?: return@mapNotNull null
        val role = obj.optionalString("title")?.trim() ?: return@mapNotNull null
        val name = obj.optionalString("value")?.trim() ?: return@mapNotNull null
        YandexTrackCredit(role = role, name = name)
    }
}

/** Parses `GET /tracks/{id}/supplement` (`description`), stripping simple HTML tags to plain text. */
internal fun parseTrackSupplement(root: JSONObject): String? {
    val raw = root.result().optionalString("description") ?: return null
    return stripHtmlToPlainText(raw).takeIf { it.isNotBlank() }
}

internal fun stripHtmlToPlainText(html: String): String {
    val withBreaks = html
        .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("</p>", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("<[^>]+>"), "")
    return withBreaks
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&laquo;", "«")
        .replace("&raquo;", "»")
        .replace("&nbsp;", " ")
        .lines()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString("\n")
}

/** Bounded per-account LRU cache of extended track details. */
internal class YandexTrackDetailsCache(private val maxEntries: Int = MAX_ENTRIES) {
    private val entries = object : LinkedHashMap<String, YandexTrackDetails>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, YandexTrackDetails>?): Boolean =
            size > maxEntries
    }

    @Synchronized
    fun get(uid: String, trackId: String): YandexTrackDetails? = entries["$uid:$trackId"]

    @Synchronized
    fun put(uid: String, details: YandexTrackDetails) {
        entries["$uid:${details.trackId}"] = details
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }

    companion object {
        const val MAX_ENTRIES = 64
    }
}
