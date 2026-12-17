package com.beykus.beygram.ui.screens.music

import com.beykus.beygram.data.music.PlaylistTrack
import com.beykus.beygram.data.music.provider.*
import com.beykus.beygram.playback.PlaybackOrigin
import kotlinx.coroutines.Job
import org.junit.Assert.*
import org.junit.Test

class SimpleMusicModelTest {
    private fun local(id: Long, account: String) = PlaylistTrack(id.toString(), "A", "B", "", 4,
        PlaybackOrigin(8, id, account), 0)
    private fun track(src: ProviderSource, id: String = "12", available: Boolean = true) =
        ProviderTrack(id, "A", listOf("B"), null, 4000, null, available, source = src)

    @Test fun previousInstallAndUnknownFutureSettingRemainAdvanced() {
        assertEquals(MusicHomeMode.Advanced, MusicHomeMode.fromKey(null))
        assertEquals(MusicHomeMode.Advanced, MusicHomeMode.fromKey("broken"))
        assertEquals(MusicHomeMode.Simple, MusicHomeMode.fromKey(MusicHomeMode.Simple.key))
    }
    @Test fun matchingTitlesAndNumericalIdsDoNotCoalesceDifferentRecordings() {
        val tg = local(12, "one")
        val ym = track(ProviderSource.Yandex)
        val sc = track(ProviderSource.SoundCloud)
        val shelf = simpleRecordings("one", sequenceOf(tg, tg, local(12,"two")), "user", listOf(ym,ym), listOf(sc,sc), yandexGeneration = 3)
        assertEquals(listOf(tg.trackKey, ym.key, sc.key), shelf.map { it.id })
        assertEquals("user", (shelf[1] as SimpleRecording.Catalog).ownerUid)
        assertNull((shelf[2] as SimpleRecording.Catalog).ownerUid)
        assertFalse((shelf[1] as SimpleRecording.Catalog).sessionMatches("user", true, 4))
    }
    @Test fun wrongSessionOfflineRowsAndWrongShelfAreRejected() {
        val ym = track(ProviderSource.Yandex)
        val sc = track(ProviderSource.SoundCloud)
        val shelf = simpleRecordings("a", sequenceOf(local(1,"b")), null, listOf(ym), listOf(ym,sc.copy(isAvailable=false)))
        assertTrue(shelf.isEmpty())
        assertFalse(SimpleRecording.Catalog(ym,"old",3).sessionMatches("new", true))
        assertFalse(SimpleRecording.Catalog(ym,"old",3).sessionMatches(null,true))
        assertTrue(SimpleRecording.Catalog(ym,"old",3).sessionMatches("old",false,3))
        assertFalse(SimpleRecording.Catalog(sc,null).sessionMatches("old",false))
        assertTrue(SimpleRecording.Catalog(sc,null).sessionMatches(null,true))
    }
    @Test fun oneSourceDoesNotCrowdOutTheOthers() {
        val rows = simpleRecordings("a",(1L..500).asSequence().map { local(it,"a") },"user",
            (1..200).map { track(ProviderSource.Yandex,it.toString()) },
            (1..200).map { track(ProviderSource.SoundCloud,it.toString()) }, yandexGeneration = 3)
        assertEquals(88, rows.size)
        assertEquals(3, rows.take(3).map { it.id.substringBefore(':') }.distinct().size)
    }
    @Test fun newTapAndNavigationInvalidateLateResults() {
        val selection = SimplePlayIntent()
        val first = selection.begin()
        val delayed = Job()
        selection.pending = delayed
        val second = selection.begin()
        assertTrue(delayed.isCancelled)
        assertFalse(selection.isCurrent(first))
        assertTrue(selection.isCurrent(second))
        selection.invalidate()
        assertFalse(selection.isCurrent(second))
    }
}
