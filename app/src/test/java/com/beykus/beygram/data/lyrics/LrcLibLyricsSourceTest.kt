package com.beykus.beygram.data.lyrics

import com.beykus.beygram.domain.lyrics.LyricsFetchResult
import com.beykus.beygram.domain.lyrics.LyricsSourceId
import com.beykus.beygram.domain.lyrics.LyricsSyncMode
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.music.TrackAudioSource
import com.beykus.beygram.domain.music.TrackIdentity
import com.beykus.beygram.domain.music.TrackPrivacyFlags
import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.playback.PlaybackOrigin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.IOException

class LrcLibLyricsSourceTest {

    private fun publicTelegramTrack(protectedChat: Boolean? = false) = TrackIdentity.fromPlaybackItem(
        PlaybackItem(
            key = "tg|acc1|chat:10:message:20|Audio|30",
            kind = MediaKind.Audio,
            path = "",
            title = "M83 — Midnight City",
            trackTitle = "Midnight City",
            performer = "M83",
            album = "Hurry Up",
            durationSeconds = 243,
            origin = PlaybackOrigin(10L, 20L, "acc1"),
        ),
        protectedChat = protectedChat,
    )

    private fun terminalTrack(artist: String, album: String = "All Babies Fly") = TrackIdentity.fromPlaybackItem(
        PlaybackItem(
            key = "tg|acc1|chat:10:message:21|Audio|31",
            kind = MediaKind.Audio,
            path = "",
            title = "Терминал",
            trackTitle = "Терминал",
            performer = artist,
            album = album,
            durationSeconds = 161,
            origin = PlaybackOrigin(10L, 21L, "acc1"),
        ),
        protectedChat = false,
    )

    private fun terminalRecord(): JSONObject {
        val lyricsfile = """
            version: '1.0'
            metadata:
              title: Терминал
              artist: LILDRUGHILL, ROCKET
              album: All Babies Fly
              duration_ms: 161000
              instrumental: false
            lines:
              - text: test line
                start_ms: 10000
                end_ms: 12000
                words:
                  - text: test
                    start_ms: 10000
                  - text: ' line'
                    start_ms: 11000
        """.trimIndent()
        return JSONObject()
            .put("trackName", "Терминал")
            .put("artistName", "LILDRUGHILL, ROCKET")
            .put("albumName", "All Babies Fly")
            .put("duration", 161.0)
            .put("instrumental", false)
            .put("hasWordSync", true)
            .put("lyricsfile", lyricsfile)
            .put("syncedLyrics", "[00:10.00]test line")
            .put("plainLyrics", "test line")
    }

    @Test
    fun multiArtistRecordKeepsWordSyncWhenOnlyThePrimaryArtistIsKnown() = runBlocking {
        val source = LrcLibLyricsSource(
            isExternalLookupEnabled = { true },
            http = LrcLibHttpClient { _, _ -> LrcLibHttpResponse(200, terminalRecord().toString()) },
        )
        val result = source.fetch(terminalTrack("LILDRUGHILL")) as LyricsFetchResult.Found
        assertEquals(LyricsSyncMode.WordSynced, result.document.syncMode)
        assertEquals("test line", result.document.lines.single().text)
        assertTrue(result.document.lines.single().words.isNotEmpty())
    }

    @Test
    fun albumMismatchStillFallsBackToTheLineSyncedRecord() = runBlocking {
        val source = LrcLibLyricsSource(
            isExternalLookupEnabled = { true },
            http = LrcLibHttpClient { _, _ -> LrcLibHttpResponse(200, terminalRecord().toString()) },
        )
        val result = source.fetch(terminalTrack("LILDRUGHILL", album = "LILDRUGHILL Videos")) as LyricsFetchResult.Found
        assertEquals("test line", result.document.lines.single().text)
        assertEquals(LyricsSyncMode.LineSynced, result.document.syncMode)
    }

    @Test
    fun noisyAlbumFieldsFallBackToABroadQuery() = runBlocking {
        val source = LrcLibLyricsSource(
            isExternalLookupEnabled = { true },
            http = LrcLibHttpClient { url, _ ->
                when {
                    url.contains("/api/get?") -> LrcLibHttpResponse(404, "")
                    url.contains("album_name=") -> LrcLibHttpResponse(200, "[]")
                    url.contains("artist_name=") -> LrcLibHttpResponse(200, "[]")
                    url.contains("q=") -> LrcLibHttpResponse(200, JSONArray().put(terminalRecord()).toString())
                    else -> LrcLibHttpResponse(200, "[]")
                }
            },
        )
        val result = source.fetch(terminalTrack("LILDRUGHILL", album = "Wrong Album")) as LyricsFetchResult.Found
        assertEquals("test line", result.document.lines.single().text)
    }

    @Test
    fun fetchesSyncedLyricsFromGetEndpointAndSendsUserAgent() = runBlocking {
        var seenUrl = ""
        var seenUa = ""
        val source = LrcLibLyricsSource(
            isExternalLookupEnabled = { true },
            http = LrcLibHttpClient { url, ua ->
                seenUrl = url
                seenUa = ua
                LrcLibHttpResponse(
                    200,
                    """{"trackName":"Midnight City","artistName":"M83","albumName":"Hurry Up","duration":243.0,"instrumental":false,"syncedLyrics":"[00:10.00]Waiting in a car","plainLyrics":"Waiting in a car"}""",
                )
            }
        )
        val result = source.fetch(publicTelegramTrack()) as LyricsFetchResult.Found
        assertEquals(LyricsSourceId.LrcLib, result.document.attribution.sourceId)
        assertEquals(LyricsSyncMode.LineSynced, result.document.syncMode)
        assertTrue(result.document.attribution.isExternalLookup)
        assertTrue(seenUrl.startsWith("https://lrclib.net/api/get?"))
        assertTrue(seenUa.contains("BeyGram"))
        assertFalse(seenUrl.contains("acc1"))
        assertFalse(seenUrl.contains("chat"))
    }

    @Test
    fun fallsBackToSearchOn404AndRejectsLiveRemix() = runBlocking {
        var calls = 0
        val source = LrcLibLyricsSource(
            isExternalLookupEnabled = { true },
            http = LrcLibHttpClient { _, _ ->
                calls += 1
                if (calls == 1) {
                    LrcLibHttpResponse(404, "")
                } else {
                    LrcLibHttpResponse(
                        200,
                        """[
                          {"trackName":"Midnight City (Live)","artistName":"M83","duration":243.0,"syncedLyrics":"[00:01.00]Live"},
                          {"trackName":"Midnight City","artistName":"M83","duration":243.0,"plainLyrics":"Studio plain"}
                        ]""",
                    )
                }
            }
        )
        val result = source.fetch(publicTelegramTrack()) as LyricsFetchResult.Found
        assertEquals(2, calls)
        assertEquals(LyricsSyncMode.Plain, result.document.syncMode)
        assertEquals("Studio plain", result.document.plainText)
    }

    @Test
    fun blocksProtectedUnknownPrivacyAndDisabledOptInBeforeNetwork() = runBlocking {
        val guardedClient = LrcLibHttpClient { _, _ -> error("must not call network") }

        val optOutSource = LrcLibLyricsSource(isExternalLookupEnabled = { false }, http = guardedClient)
        assertFalse(optOutSource.supports(publicTelegramTrack(protectedChat = false)))
        assertTrue(optOutSource.fetch(publicTelegramTrack(protectedChat = false)) is LyricsFetchResult.NotFound)

        val optInSource = LrcLibLyricsSource(isExternalLookupEnabled = { true }, http = guardedClient)
        assertFalse(optInSource.supports(publicTelegramTrack(protectedChat = true)))
        assertTrue(optInSource.fetch(publicTelegramTrack(protectedChat = true)) is LyricsFetchResult.NotFound)

        assertFalse(optInSource.supports(publicTelegramTrack(protectedChat = null)))
        assertTrue(optInSource.fetch(publicTelegramTrack(protectedChat = null)) is LyricsFetchResult.NotFound)
    }

    @Test
    fun unverifiedEnhancedLrcDisplaysOnlyTheLineTiming() = runBlocking {
        val raw = "[00:01.00]<00:01.00>Word <00:01.50>timing"
        val source = LrcLibLyricsSource(
            isExternalLookupEnabled = { true },
            http = LrcLibHttpClient { _, _ ->
                LrcLibHttpResponse(
                    200,
                    org.json.JSONObject()
                        .put("trackName", "Midnight City")
                        .put("artistName", "M83")
                        .put("albumName", "Other Album")
                        .put("duration", 243)
                        .put("syncedLyrics", raw)
                        .toString(),
                )
            },
        )
        val result = source.fetch(publicTelegramTrack()) as LyricsFetchResult.Found
        assertEquals(LyricsSyncMode.LineSynced, result.document.syncMode)
        assertEquals("Word timing", result.document.lines.single().text)
        assertTrue(result.document.lines.single().words.isEmpty())
    }

    @Test
    fun lyricsfileKeepsSegmentEndsAndUnicodeWithARestBetweenSegments() = runBlocking {
        val result = fetchLyricsfile(validLyricsfile) as LyricsFetchResult.Found
        assertEquals(LyricsSyncMode.WordSynced, result.document.syncMode)
        val line = result.document.lines.single()
        assertEquals(1_200L, line.startMs)
        assertEquals(3_200L, line.endMs)
        assertEquals("北 🎵 שלום", line.text)
        assertEquals(listOf(1_600L, 2_500L, 3_050L), line.words.map { it.endMs })
        assertEquals(listOf("北 ", "🎵 ", "שלום"), line.words.map {
            line.text.substring(it.startCharIndex, it.endCharIndexExclusive)
        })
    }

    @Test
    fun conflictingRecordingAndUnsupportedYamlFallBackToExistingLrc() = runBlocking {
        for (invalid in listOf(
            validLyricsfile.replace("Midnight City", "Midnight City (Live)"),
            validLyricsfile.replace("243000", "231000"),
            validLyricsfile.replace("Hurry Up", "Other Album"),
            validLyricsfile.replace("version: '1.0'", "version: '2.0'"),
            "version: '2.0'\n$validLyricsfile",
            validLyricsfile.replace("metadata:", "metadata: !!java.lang.String"),
        )) {
            val result = fetchLyricsfile(invalid) as LyricsFetchResult.Found
            assertEquals(LyricsSyncMode.LineSynced, result.document.syncMode)
            assertEquals("Line fallback", result.document.lines.single().text)
        }
    }

    @Test
    fun missingWordEndsKeepExactStartsAndUseTheNextSourceCueAsBoundary() = runBlocking {
        val withoutEnds = validLyricsfile
            .replace(", end_ms: 1600", "")
            .replace(", end_ms: 2500", "")
            .replace(", end_ms: 3050", "")
        val result = fetchLyricsfile(withoutEnds) as LyricsFetchResult.Found
        assertEquals(LyricsSyncMode.WordSynced, result.document.syncMode)
        val line = result.document.lines.single()
        assertEquals(listOf(1_200L, 2_100L, 2_500L), line.words.map { it.startMs })
        assertEquals(listOf(2_100L, 2_500L, 3_200L), line.words.map { it.endMs })
        assertEquals(line.text, line.words.joinToString("") {
            line.text.substring(it.startCharIndex, it.endCharIndexExclusive)
        })
    }

    private suspend fun fetchLyricsfile(yaml: String): LyricsFetchResult =
        LrcLibLyricsSource(
            isExternalLookupEnabled = { true },
            http = LrcLibHttpClient { _, _ ->
                LrcLibHttpResponse(
                    200,
                    org.json.JSONObject()
                        .put("trackName", "Midnight City")
                        .put("artistName", "M83")
                        .put("albumName", "Hurry Up")
                        .put("duration", 243)
                        .put("lyricsfile", yaml)
                        .put("syncedLyrics", "[00:01.20]Line fallback")
                        .toString(),
                )
            },
        ).fetch(publicTelegramTrack())

    private val validLyricsfile = """
        version: '1.0'
        metadata:
          title: Midnight City
          artist: M83
          album: Hurry Up
          duration_ms: 243000
        lines:
          - text: "北 🎵 שלום"
            start_ms: 1200
            end_ms: 3200
            words:
              - {text: "北 ", start_ms: 1200, end_ms: 1600}
              - {text: "🎵 ", start_ms: 2100, end_ms: 2500}
              - {text: "שלום", start_ms: 2500, end_ms: 3050}
    """.trimIndent()

    @Test(expected = IOException::class)
    fun boundedReaderRejectsOversizedHttpResponses() {
        val oversized = ByteArray(LrcLibLyricsSource.MAX_RESPONSE_BYTES + 1) { 'a'.code.toByte() }
        LrcLibLyricsSource.readBoundedUtf8(ByteArrayInputStream(oversized))
    }

    private fun yandexCatalogTrack(
        systemPrivate: Boolean = false,
        protectedChat: Boolean? = false,
        isRestrictedCatalog: Boolean = true,
    ) = TrackIdentity(
        playbackKey = "ym:12345",
        accountId = "ym_acc_secret",
        audioSource = TrackAudioSource.YandexMusic,
        providerTrackId = "12345",
        title = "Midnight City",
        artist = "M83",
        album = "Hurry Up",
        durationMs = 243_000L,
        localFilePath = null,
        privacy = TrackPrivacyFlags(
            systemPrivate = systemPrivate,
            protectedChat = protectedChat,
            isRestrictedCatalog = isRestrictedCatalog,
        ),
    )

    @Test
    fun yandexCatalogTrackAllowsLrcLibWhenOptInEnabledAndSendsOnlyPublicMetadata() = runBlocking {
        var seenUrl = ""
        val source = LrcLibLyricsSource(
            isExternalLookupEnabled = { true },
            http = LrcLibHttpClient { url, _ ->
                seenUrl = url
                LrcLibHttpResponse(
                    200,
                    """{"trackName":"Midnight City","artistName":"M83","albumName":"Hurry Up","duration":243.0,"instrumental":false,"syncedLyrics":"[00:10.00]Waiting in a car"}""",
                )
            },
        )
        val track = yandexCatalogTrack(isRestrictedCatalog = true)
        assertTrue(source.supports(track))
        val result = source.fetch(track) as LyricsFetchResult.Found
        assertEquals(LyricsSourceId.LrcLib, result.document.attribution.sourceId)
        assertTrue(result.document.attribution.isExternalLookup)
        assertTrue(seenUrl.startsWith("https://lrclib.net/api/get?"))
        assertFalse(seenUrl.contains("12345"))
        assertFalse(seenUrl.contains("ym_acc_secret"))
        assertFalse(seenUrl.contains("ym:"))
    }

    @Test
    fun yandexCatalogTrackBlocksLrcLibWhenOptOutOrPrivateOrProtected() = runBlocking {
        val guarded = LrcLibHttpClient { _, _ -> error("must not call network") }

        val optOutSource = LrcLibLyricsSource(isExternalLookupEnabled = { false }, http = guarded)
        val publicYandex = yandexCatalogTrack(isRestrictedCatalog = true)
        assertFalse(optOutSource.supports(publicYandex))
        assertTrue(optOutSource.fetch(publicYandex) is LyricsFetchResult.NotFound)

        val optInSource = LrcLibLyricsSource(isExternalLookupEnabled = { true }, http = guarded)
        for (blocked in listOf(
            yandexCatalogTrack(systemPrivate = true),
            yandexCatalogTrack(protectedChat = true),
            yandexCatalogTrack(protectedChat = null),
        )) {
            assertFalse(optInSource.supports(blocked))
            assertTrue(optInSource.fetch(blocked) is LyricsFetchResult.NotFound)
        }
    }
}
