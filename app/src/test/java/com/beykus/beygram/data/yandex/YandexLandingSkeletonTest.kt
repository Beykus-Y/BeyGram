package com.beykus.beygram.data.yandex

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** Synthetic answers in the contract's shape (block title under `data`); not yet checked against the live API. */
class YandexLandingSkeletonTest {

    private val api = YandexApi(YandexHttp())

    @Test
    fun readsTitlesAndSourceUnderDataAndKeepsUnknownTypes() {
        val root = JSONObject(
            """{"result":{"title":"Главная","blocks":[
                {"type":"personal","id":"b1","data":{"title":"For you","source":{"uri":"/landing/block/b1"}}},
                {"type":"mystery","id":"b2","data":{"title":null}},
                {"type":null,"id":"b3"},
                {"data":{"title":"no id"}}
            ]}}""",
        )
        val skeleton = api.parseLandingSkeleton(root, limit = 10)
        assertEquals("Главная", skeleton.title)
        assertEquals(
            listOf(
                YandexLandingBlock("personal", "b1", "For you", "/landing/block/b1"),
                YandexLandingBlock("mystery", "b2", null, null),
                YandexLandingBlock("unknown", "b3", null, null),
            ),
            skeleton.blocks,
        )
    }

    @Test
    fun rootTitleIsNotReadAsABlockTitle() {
        val root = JSONObject("""{"result":{"blocks":[{"id":"a","title":"root only"}]}}""")
        assertEquals(listOf(YandexLandingBlock("unknown", "a", null, null)), api.parseLandingSkeleton(root, 5).blocks)
    }

    @Test
    fun missingBlocksIsEmptyAndLimitIsClampedAtZero() {
        assertEquals(emptyList<YandexLandingBlock>(), api.parseLandingSkeleton(JSONObject("""{"result":{}}"""), 5).blocks)
        val root = JSONObject("""{"result":{"blocks":[{"id":"a"},{"id":"b"}]}}""")
        assertEquals(emptyList<YandexLandingBlock>(), api.parseLandingSkeleton(root, limit = -2).blocks)
        assertEquals(listOf("a"), api.parseLandingSkeleton(root, limit = 1).blocks.map { it.id })
    }
}
