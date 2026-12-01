package com.beykus.beygram.data.yandex

import org.json.JSONArray
import org.json.JSONObject

/**
 * One block of a landing page (a row of recommendations, charts, new releases, ...). [type] is what the server calls the
 * block; the screen decides which types it knows and skips the rest. The layout is not yet checked against the live API.
 */
internal data class YandexLandingBlock(val type: String, val id: String, val title: String?)

/** A landing page skeleton: its blocks in server order, each kept as the server sent it. */
internal data class YandexLandingSkeleton(val blocks: List<YandexLandingBlock>)

/**
 * Reads a `/landing/skeleton/{id}` answer. Entries without an id are skipped. An unknown block type is kept, not dropped,
 * so a screen can show it later or skip it. A missing blocks array is an empty skeleton, and [limit] caps the list
 * (a negative limit gives an empty list).
 */
internal fun YandexApi.parseLandingSkeleton(root: JSONObject, limit: Int): YandexLandingSkeleton {
    val result = root.result()
    val array = result.optJSONArray("blocks") ?: JSONArray()
    val blocks = (0 until array.length()).mapNotNull { index ->
        val item = array.optJSONObject(index) ?: return@mapNotNull null
        val id = item.optionalString("id") ?: return@mapNotNull null
        YandexLandingBlock(
            type = item.optionalString("type") ?: "unknown",
            id = id,
            title = item.optionalString("title"),
        )
    }.take(limit.coerceAtLeast(0))
    return YandexLandingSkeleton(blocks)
}
