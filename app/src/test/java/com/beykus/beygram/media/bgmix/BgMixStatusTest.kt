package com.beykus.beygram.media.bgmix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BgMixStatusTest {

    @Test
    fun parsesQueueDecksAndTransitionState() {
        val json = """
        {"paused":false,"master":1,"transitionActive":true,"transitionAvailable":true,
         "transitionType":"xfade","transitionProgress":0.25,"preparingNext":false,
         "preparedPcmBytes":67108864,"retiredPcmBytes":1024,"preparationReservedBytes":285212672,"pcmBudgetBytes":419430400,"preparedCount":2,"preparingCount":1,
         "preparingName":"","preparingProgress":0.0,"lastError":"","status":"Mixing",
         "decks":[{"loaded":true,"playing":false,"ended":false,"positionSeconds":12.5,"durationSeconds":200.0,"bpm":123.0},
                  {"loaded":true,"trackId":8,"playing":true,"ended":false,"positionSeconds":0.5,"durationSeconds":180.0,"bpm":120.0}],
         "queue":[{"id":7,"name":"Трек ✨ один","state":"played","progress":1.0,"bpm":123.0,"durationSeconds":200.0,"error":""}]}
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val status = BgMixStatus.parse(json)!!

        assertEquals(1, status.master)
        assertTrue(status.transitionActive)
        assertEquals(2, status.decks.size)
        assertEquals(12.5, status.decks[0].positionSeconds, 1e-9)
        assertTrue(status.decks[1].playing)
        assertEquals(8L, status.decks[1].trackId)
        assertEquals(67108864L, status.preparedPcmBytes)
        assertEquals(1024L, status.retiredPcmBytes)
        assertEquals(285212672L, status.preparationReservedBytes)
        assertEquals(419430400L, status.pcmBudgetBytes)
        assertEquals(2, status.preparedCount)
        assertEquals(1, status.preparingCount)
        assertEquals(1, status.queue.size)
        assertEquals("Трек ✨ один", status.queue[0].name)
        assertEquals("played", status.queue[0].state)
        assertEquals(7L, status.queue[0].id)
    }

    @Test
    fun audibleClockMatchesTheSameMasterAcrossTicksPauseSeekAndHandover() {
        val frames = listOf(
            """{"master":0,"decks":[{"positionSeconds":4.0},{"positionSeconds":0.0}],"queue":[{"id":1,"state":"playing"}]}""",
            """{"master":0,"decks":[{"positionSeconds":4.05},{"positionSeconds":0.0}],"queue":[{"id":1,"state":"playing"}]}""",
            """{"paused":true,"master":0,"decks":[{"positionSeconds":4.05},{}],"queue":[{"id":1,"state":"playing"}]}""",
            """{"master":0,"decks":[{"positionSeconds":1.0},{}],"queue":[{"id":1,"state":"playing"}]}""",
            """{"master":1,"transitionActive":true,"decks":[{"positionSeconds":20.0},{"positionSeconds":0.5}],
                "queue":[{"id":1,"state":"played"},{"id":2,"state":"playing"}]}""",
        ).map { it.toByteArray(Charsets.UTF_8) }

        val snapshots = frames.map { checkNotNull(BgMixStatus.parse(it)) }
        assertEquals(listOf(4.0, 4.05, 4.05, 1.0, 0.5), frames.map { BgMixStatus.parseMasterPosition(it) })
        assertEquals(snapshots.map { it.decks[it.master].positionSeconds }, frames.map { BgMixStatus.parseMasterPosition(it) })
        assertEquals(snapshots[0].queue, snapshots[1].queue)
        assertTrue(snapshots[2].paused)
        assertTrue(snapshots.last().transitionActive)
        assertEquals(listOf("played", "playing"), snapshots.last().queue.map { it.state })
    }

    @Test
    fun audibleClockRejectsMissingMasterAndTheSameMalformedEntries() {
        val invalid = listOf(
            "{not json",
            """{"master":3,"decks":[{"positionSeconds":1.0}]}""",
            """{"decks":[{"positionSeconds":1.0},42]}""",
            """{"decks":[{"positionSeconds":1.0}],"queue":[42]}""",
        )
        for (raw in invalid) assertNull(BgMixStatus.parseMasterPosition(raw.toByteArray()))
        assertNull(BgMixStatus.parseMasterPosition(null))
        assertNull(BgMixStatus.parseMasterPosition(ByteArray(0)))
    }

    @Test
    fun malformedOrEmptyInputReturnsNull() {
        assertNull(BgMixStatus.parse(null))
        assertNull(BgMixStatus.parse(ByteArray(0)))
        assertNull(BgMixStatus.parse("{not json".toByteArray()))
    }

    @Test
    fun missingFieldsFallBackToDefaults() {
        val status = BgMixStatus.parse("{}".toByteArray())!!
        assertEquals(false, status.paused)
        assertEquals(0, status.queue.size)
        assertEquals(0, status.decks.size)
    }
}
