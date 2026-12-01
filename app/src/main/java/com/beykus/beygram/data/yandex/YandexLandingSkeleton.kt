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
    /** The block's `data.show_policy` (`SHOW_AND_LOAD` or `LOAD_AND_SHOW`), kept as sent; null when absent. */
    val showPolicy: String? = null,
    /** The tabs of a `TABS` block, read from the same answer; null for every other block. */
    val tabs: YandexLandingTabs? = null,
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
        landingBlockOf(array.optJSONObject(index) ?: return@mapNotNull null)
    }.take(limit.coerceAtLeast(0))
    return YandexLandingSkeleton(title = result.optionalString("title"), blocks = blocks)
}

/**
 * One block as the server sent it, or null when it has no id. Shared by the flat skeleton and by the blocks inside a
 * `TABS` block, so both read `type`, `data.title`, `data.source.uri` and `data.show_policy` the same way.
 */
internal fun landingBlockOf(item: JSONObject): YandexLandingBlock? {
    val id = item.optionalString("id") ?: return null
    val data = item.optJSONObject("data")
    return YandexLandingBlock(
        type = item.optionalString("type") ?: "unknown",
        id = id,
        title = data?.optionalString("title"),
        sourceUri = data?.optJSONObject("source")?.optionalString("uri"),
        showPolicy = data?.optionalString("show_policy"),
        tabs = if (item.optionalString("type") == YANDEX_LANDING_TABS_TYPE) parseLandingTabs(item) else null,
    )
}
