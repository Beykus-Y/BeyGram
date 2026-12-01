package com.beykus.beygram.data.yandex

import org.json.JSONArray
import org.json.JSONObject

/**
 * One block of a landing page (a row of recommendations, charts, new releases, ...). [type] is what the server calls the
 * block; the screen decides which types it knows and skips the rest. [title] is the block's `data.title` and [sourceUri]
 * its `data.source.uri`, where its items are loaded from. Shape taken from the cross-checked contract (#1287 comment
 * 7309295938, §5); not yet confirmed on a live answer.
 */
internal data class YandexLandingBlock(
    val type: String,
    val id: String,
    val title: String?,
    val sourceUri: String? = null,
)

/** A landing page skeleton: its title and blocks in server order, each kept as the server sent it. */
internal data class YandexLandingSkeleton(val title: String?, val blocks: List<YandexLandingBlock>)

/**
 * Reads a `/landing/skeleton/{id}` answer. The title and each block's title sit under `data`, not at the block's root;
 * `data.source.uri` is the address of the block's items. Entries without an id are skipped. An unknown block type is kept,
 * not dropped, so a screen can show it later or skip it. A missing blocks array is an empty skeleton, and [limit] caps the
 * list (a negative limit gives an empty list).
 */
internal fun YandexApi.parseLandingSkeleton(root: JSONObject, limit: Int): YandexLandingSkeleton {
    val result = root.result()
    val array = result.optJSONArray("blocks") ?: JSONArray()
    val blocks = (0 until array.length()).mapNotNull { index ->
        val item = array.optJSONObject(index) ?: return@mapNotNull null
        val id = item.optionalString("id") ?: return@mapNotNull null
        val data = item.optJSONObject("data")
        YandexLandingBlock(
            type = item.optionalString("type") ?: "unknown",
            id = id,
            title = data?.optionalString("title"),
            sourceUri = data?.optJSONObject("source")?.optionalString("uri"),
        )
    }.take(limit.coerceAtLeast(0))
    return YandexLandingSkeleton(title = result.optionalString("title"), blocks = blocks)
}
