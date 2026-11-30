package com.beykus.beygram.data.yandex

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** Synthetic answers only: the landing layout is not yet checked against the live API. */
class YandexLandingSkeletonTest {

    private val api = YandexApi(YandexHttp())

    @Test
    fun keepsUnknownTypesAndSkipsEntriesWithoutAnId() {
        val root = JSONObject(
            """{"result":{"blocks":[
                {"type":"personal","id":"b1","title":"For you"},
                {"type":"mystery","id":"b2","title":null},
                {"type":null,"id":"b3"},
                {"title":"no id"}
            ]}}""",
        )
        val skeleton = api.parseLandingSkeleton(root, limit = 10)
        assertEquals(
            listOf(
                YandexLandingBlock("personal", "b1", "For you"),
                YandexLandingBlock("mystery", "b2", null),
                YandexLandingBlock("unknown", "b3", null),
            ),
            skeleton.blocks,
        )
    }

    @Test
    fun missingBlocksIsEmptyAndLimitIsClampedAtZero() {
        assertEquals(emptyList<YandexLandingBlock>(), api.parseLandingSkeleton(JSONObject("""{"result":{}}"""), 5).blocks)
        val root = JSONObject("""{"result":{"blocks":[{"id":"a"},{"id":"b"}]}}""")
        assertEquals(emptyList<YandexLandingBlock>(), api.parseLandingSkeleton(root, limit = -2).blocks)
        assertEquals(listOf("a"), api.parseLandingSkeleton(root, limit = 1).blocks.map { it.id })
    }
}
