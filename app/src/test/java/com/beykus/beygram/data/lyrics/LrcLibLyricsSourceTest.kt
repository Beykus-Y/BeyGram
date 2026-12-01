package com.beykus.beygram.data.lyrics

import com.beykus.beygram.domain.lyrics.LyricsFetchResult
import com.beykus.beygram.domain.lyrics.LyricsSourceId
import com.beykus.beygram.domain.lyrics.LyricsSyncMode
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.music.TrackIdentity
import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.playback.PlaybackOrigin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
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
}
