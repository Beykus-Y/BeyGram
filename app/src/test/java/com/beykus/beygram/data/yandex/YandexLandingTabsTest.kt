package com.beykus.beygram.data.yandex

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Synthetic answers in the contract's shape (§5, tabs); not yet checked against the live API. */
class YandexLandingTabsTest {

    private fun tabsBlock(json: String): JSONObject = JSONObject(json)

    @Test
    fun readsTabsWithTheirBlocksAndShowPolicy() {
        val block = tabsBlock(
            """{"id":"TABS_BLOCK","type":"TABS","data":{"source":{"uri":"/landing/skeleton/main/tabs"},
                "selected_tab_index":1,"tabs":[
                  {"id":"t0","title":"Для вас","blocks":[
                    {"id":"c1","type":"CHART_TRACKS","data":{"show_policy":"SHOW_AND_LOAD","title":"Чарт",
                      "source":{"uri":"/landing/block/chart","count":50}}}
                  ]},
                  {"id":"t1","title":"Новое","blocks":[
                    {"id":"n1","type":"NEW_RELEASES","data":{"show_policy":"LOAD_AND_SHOW","title":"Новинки"}},
                    {"type":"NEW_RELEASES","data":{"title":"no id"}}
                  ]}
                ]}}""",
        )
        val tabs = parseLandingTabs(block)!!
        assertEquals(1, tabs.selectedIndex)
        assertEquals(
            listOf(
                YandexLandingTab(
                    "t0",
                    "Для вас",
                    listOf(YandexLandingBlock("CHART_TRACKS", "c1", "Чарт", "/landing/block/chart", "SHOW_AND_LOAD")),
                ),
                YandexLandingTab(
                    "t1",
                    "Новое",
                    listOf(YandexLandingBlock("NEW_RELEASES", "n1", "Новинки", null, "LOAD_AND_SHOW")),
                ),
            ),
            tabs.tabs,
        )
    }

    @Test
    fun selectedIndexIsClampedAndTabWithoutIdKeepsItsPosition() {
        val block = tabsBlock(
            """{"id":"T","type":"TABS","data":{"selected_tab_index":9,"tabs":[{"title":"a"},{"id":"x"}]}}""",
        )
        val tabs = parseLandingTabs(block)!!
        assertEquals(1, tabs.selectedIndex)
        assertEquals(listOf("tab-0", "x"), tabs.tabs.map { it.id })
    }

    @Test
    fun notTabsBlockOrMissingTabsArrayIsNull() {
        assertNull(parseLandingTabs(tabsBlock("""{"id":"a","type":"CHART_TRACKS","data":{"tabs":[]}}""")))
        assertNull(parseLandingTabs(tabsBlock("""{"id":"a","type":"TABS","data":{}}""")))
        assertNull(parseLandingTabs(tabsBlock("""{"id":"a","type":"TABS"}""")))
    }

    @Test
    fun emptyTabsGiveZeroSelectedIndex() {
        val tabs = parseLandingTabs(tabsBlock("""{"id":"a","type":"TABS","data":{"selected_tab_index":2,"tabs":[]}}"""))!!
        assertEquals(0, tabs.selectedIndex)
        assertEquals(emptyList<YandexLandingTab>(), tabs.tabs)
    }

    @Test
    fun skeletonCarriesTabsOnlyOnTabsBlocks() {
        val api = YandexApi(YandexHttp())
        val root = JSONObject(
            """{"result":{"blocks":[
                {"id":"T","type":"TABS","data":{"selected_tab_index":0,"tabs":[{"id":"a","title":"A","blocks":[{"id":"x","type":"NEW_RELEASES"}]}]}},
                {"id":"P","type":"CHART_TRACKS","data":{"title":"Chart"}}
            ]}}""",
        )
        val blocks = api.parseLandingSkeleton(root, limit = 10).blocks
        assertEquals(1, blocks[0].tabs!!.tabs.size)
        assertEquals("x", blocks[0].tabs!!.tabs[0].blocks[0].id)
        assertNull(blocks[1].tabs)
    }
}
