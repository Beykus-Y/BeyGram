package com.beykus.beygram.data.lyrics

import com.beykus.beygram.domain.lyrics.LyricsAttribution
import com.beykus.beygram.domain.lyrics.LyricsDocument
import com.beykus.beygram.domain.lyrics.LyricsFetchResult
import com.beykus.beygram.domain.lyrics.LyricsLoadState
import com.beykus.beygram.domain.lyrics.LyricsSource
import com.beykus.beygram.domain.lyrics.LyricsSourceId
import com.beykus.beygram.domain.lyrics.LyricsSyncMode
import com.beykus.beygram.domain.lyrics.RichLyricLine
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.music.TrackIdentity
import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.playback.PlaybackOrigin
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LyricsAuditRegressionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun publicTelegramTrack(accountId: String, key: String) = TrackIdentity.fromPlaybackItem(
        PlaybackItem(
            key = key,
            kind = MediaKind.Audio,
            path = "",
            title = "Artist — Track",
            trackTitle = "Track",
            performer = "Artist",
            durationSeconds = 180,
            origin = PlaybackOrigin(1L, 2L, accountId),
            accountId = accountId,
        ),
        protectedChat = false,
    )

    @Test
    fun retryable429CreatesBoundedBackoffNegativeCache() = runBlocking {
        var nowMs = 1_000L
        var calls = 0
        val source = LrcLibLyricsSource(
            http = LrcLibHttpClient { _, _ ->
                calls++
                LrcLibHttpResponse(code = 429, body = "", retryAfterSeconds = 45L)
            },
            isExternalLookupEnabled = { true },
        )
        val repo = LyricsRepository(
            sources = listOf(source),
            diskCache = null,
            now = { nowMs },
        )
        val settings = LyricsSourceSettings(
            externalLookupEnabled = true,
            embeddedTagsEnabled = false,
            yandexEnabled = false,
            lrcLibEnabled = true,
        )
        val id = publicTelegramTrack("acc-1", "tg:1")
        val first = repo.observeLyrics(id, settings).toList()
        assertTrue(first.last() is LyricsLoadState.Unavailable)
        assertEquals(1, calls)

        // Within 45s Retry-After window: served from negative backoff cache without hitting LRCLIB again.
        nowMs += 30_000L
        val second = repo.observeLyrics(id, settings).toList()
        assertTrue(second.last() is LyricsLoadState.Unavailable)
        assertEquals(1, calls)

        // Past 45s Retry-After window: allowed to retry.
        nowMs += 20_000L
        repo.observeLyrics(id, settings).toList()
        assertEquals(2, calls)
    }

    @Test
    fun clearAccountCacheOffMainClearsOnlyTargetAccountEntries() = runBlocking {
        val disk = LyricsDiskCache(tempFolder.newFolder("lyrics-v1"))
        val doc = LyricsDocument(
            syncMode = LyricsSyncMode.Plain,
            lines = listOf(RichLyricLine(startMs = 0L, text = "Hello")),
            plainText = "Hello",
            attribution = LyricsAttribution(LyricsSourceId.LrcLib, "LRCLIB"),
        )
        val id1 = publicTelegramTrack("acc-1", "tg:10")
        val id2 = publicTelegramTrack("acc-2", "tg:20")
        var calls = 0
        val source = object : LyricsSource {
            override val id = LyricsSourceId.LrcLib
            override val isExternalNetwork = false
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity): LyricsFetchResult {
                calls++
                return LyricsFetchResult.Found(doc, 1f)
            }
        }
        val repo = LyricsRepository(sources = listOf(source), diskCache = disk, now = { 10_000L })
        val settings = LyricsSourceSettings(externalLookupEnabled = true)

        repo.observeLyrics(id1, settings).toList()
        repo.observeLyrics(id2, settings).toList()
        assertEquals(2, calls)

        repo.clearAccountCacheOffMain("acc-1")
        val diskReader = LyricsRepository(sources = emptyList(), diskCache = disk, now = { 10_000L })
        assertTrue(diskReader.observeLyrics(id1, settings).toList().last() is LyricsLoadState.Unavailable)
        assertTrue(diskReader.observeLyrics(id2, settings).toList().last() is LyricsLoadState.Ready)

        // acc-2 stays cached, acc-1 must re-fetch.
        repo.observeLyrics(id2, settings).toList()
        assertEquals(2, calls)
        repo.observeLyrics(id1, settings).toList()
        assertEquals(3, calls)
    }

    @Test
    fun legacyDiskCacheEntriesRemainReadableAndAreClearedOnLogoutWithoutTouchingOtherAccounts() {
        val dir = tempFolder.newFolder("lyrics-legacy")
        val disk = LyricsDiskCache(dir)
        val doc = LyricsDocument(
            syncMode = LyricsSyncMode.Plain,
            lines = listOf(RichLyricLine(startMs = 0L, text = "Legacy")),
            plainText = "Legacy",
            attribution = LyricsAttribution(LyricsSourceId.LrcLib, "LRCLIB"),
        )
        val version = LyricsDocument.CURRENT_FORMAT_VERSION
        val legacyKey = "acc-1|tg:legacy|v$version"
        disk.put(legacyKey, doc, ttlMs = 60_000L, nowMs = 10_000L)
        // Simulate a legacy-format disk entry by stripping the new "accountId" field from the JSON file.
        val legacyFile = dir.listFiles()!!.single { it.name.endsWith(".json") }
        val stripped = org.json.JSONObject(legacyFile.readText(java.nio.charset.StandardCharsets.UTF_8)).apply {
            remove("accountId")
        }
        legacyFile.writeText(stripped.toString(), java.nio.charset.StandardCharsets.UTF_8)

        // Legacy entry must still be readable before logout.
        assertNotNull(disk.get(legacyKey, 10_000L))

        disk.put("acc-1|tg:new|v$version", doc, ttlMs = 60_000L, nowMs = 10_000L)
        disk.put("acc-2|tg:other|v$version", doc, ttlMs = 60_000L, nowMs = 10_000L)

        disk.removeByAccount("acc-1")

        // acc-1 and legacy untagged entry are cleared; acc-2 remains intact.
        assertNull(disk.get(legacyKey, 10_000L))
        assertNull(disk.get("acc-1|tg:new|v$version", 10_000L))
        assertNotNull(disk.get("acc-2|tg:other|v$version", 10_000L))
    }
}
