package com.beykus.beygram.data.yandex

import org.json.JSONArray
import org.json.JSONObject

/** The block type that carries tabs. Only a block of this type holds `data.tabs`; other blocks are not searched. */
internal const val YANDEX_LANDING_TABS_TYPE = "TABS"

/** One tab of a `TABS` block: its id, its title and the blocks it shows, in server order. */
internal data class YandexLandingTab(
    val id: String,
    val title: String?,
    val blocks: List<YandexLandingBlock>,
)

/** The tabs of a `TABS` block. [selectedIndex] is the server's `selected_tab_index`, clamped into the tab range. */
internal data class YandexLandingTabs(
    val selectedIndex: Int,
    val tabs: List<YandexLandingTab>,
)

/**
 * Reads the tabs of a raw `TABS` block (the block object as the skeleton sent it). Returns null when the block is not a
 * `TABS` block or has no `data.tabs` array. A tab without an id keeps its position as `tab-<index>`, so
 * [YandexLandingTabs.selectedIndex] still points at the right tab. Blocks inside a tab follow [landingBlockOf]: an
 * unknown type is kept, and a block without an id is skipped. The tab captions and covers come from a second
 * request (`…/tabs`), so they are not read here.
 */
internal fun parseLandingTabs(block: JSONObject): YandexLandingTabs? {
    if (block.optionalString("type") != YANDEX_LANDING_TABS_TYPE) return null
    val data = block.optJSONObject("data") ?: return null
    val array: JSONArray = data.optJSONArray("tabs") ?: return null
    val tabs = (0 until array.length()).map { index ->
        val tab = array.optJSONObject(index) ?: JSONObject()
        val blocks = tab.optJSONArray("blocks") ?: JSONArray()
        YandexLandingTab(
            id = tab.optionalString("id") ?: "tab-$index",
            title = tab.optionalString("title"),
            blocks = (0 until blocks.length()).mapNotNull { blockIndex ->
                blocks.optJSONObject(blockIndex)?.let(::landingBlockOf)
            },
        )
    }
    val selected = data.optInt("selected_tab_index", 0)
    return YandexLandingTabs(
        selectedIndex = if (tabs.isEmpty()) 0 else selected.coerceIn(0, tabs.lastIndex),
        tabs = tabs,
    )
}
