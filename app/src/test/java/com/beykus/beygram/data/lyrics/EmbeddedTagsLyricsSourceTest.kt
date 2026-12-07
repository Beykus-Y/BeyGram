package com.beykus.beygram.data.lyrics

import com.beykus.beygram.domain.lyrics.LyricsFetchResult
import com.beykus.beygram.domain.lyrics.LyricsLoadState
import com.beykus.beygram.domain.lyrics.LyricsUnavailableReasonV2
import com.beykus.beygram.domain.lyrics.LyricsSourceId
import com.beykus.beygram.domain.lyrics.LyricsSyncMode
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.music.TrackIdentity
import com.beykus.beygram.playback.PlaybackItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.nio.charset.StandardCharsets

class EmbeddedTagsLyricsSourceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun readsId3v2UsltLyricsFromMp3Header() = runBlocking {
        val file = tempFolder.newFile("sample.mp3")
        writeId3v2UsltMp3(file, "[00:01.00]Tag line one\n[00:02.00]Tag line two")

        val identity = TrackIdentity.fromPlaybackItem(
            PlaybackItem(
                key = "local|legacy|${file.absolutePath}",
                kind = MediaKind.Audio,
                path = file.absolutePath,
                title = "Sample",
                durationSeconds = 60,
            )
        )
        val source = EmbeddedTagsLyricsSource()
        assertTrue(source.supports(identity))
        val result = source.fetch(identity) as LyricsFetchResult.Found
        assertEquals(LyricsSourceId.EmbeddedTags, result.document.attribution.sourceId)
        assertEquals(LyricsSyncMode.LineSynced, result.document.syncMode)
        assertEquals("Tag line one", result.document.lines[0].text)
        assertFalse(result.document.attribution.isExternalLookup)
    }

    @Test
    fun aLocalReadErrorIsReportedWithoutCachingTheTrackAsHavingNoLyrics() = runBlocking {
        val file = tempFolder.newFile("temporarily-unreadable.mp3").apply { writeBytes(ByteArray(32)) }
        val track = TrackIdentity.fromPlaybackItem(
            PlaybackItem("local|embedded|error", MediaKind.Audio, file.absolutePath, "Fixture", 30),
        )
        val reads = AtomicInteger()
        val source = EmbeddedTagsLyricsSource { _ ->
            if (reads.incrementAndGet() == 1) throw IOException("Fixture read failed")
            "Recovered local lyrics"
        }
        val repo = LyricsRepository(listOf(source))
        val settings = LyricsSourceSettings(externalLookupEnabled = false)

        assertEquals(
            LyricsLoadState.Unavailable(LyricsUnavailableReasonV2.Failed),
            repo.observeLyrics(track, settings).toList().last(),
        )
        val recovered = repo.observeLyrics(track, settings).toList().last() as LyricsLoadState.Ready
        assertEquals("Recovered local lyrics", recovered.document.plainText)
        assertEquals(2, reads.get())
    }

    @Test
    fun aCancelledReadDoesNotBecomeAReportedFailureOrMiss() {
        val file = tempFolder.newFile("cancelled.mp3").apply { writeBytes(ByteArray(32)) }
        val track = TrackIdentity.fromPlaybackItem(
            PlaybackItem("local|embedded|cancelled", MediaKind.Audio, file.absolutePath, "Fixture", 30),
        )
        val cancelled = CancellationException("Track changed")
        val source = EmbeddedTagsLyricsSource { _ -> throw cancelled }

        val observed = assertThrows(CancellationException::class.java) {
            runBlocking { source.fetch(track) }
        }
        assertEquals(cancelled.message, observed.message)
    }

    @Test
    fun rejectsSecretMediaForEmbeddedTagReads() {
        val file = tempFolder.newFile("secret.mp3")
        val identity = TrackIdentity.fromPlaybackItem(
            PlaybackItem(
                key = "tg|legacy|chat:1:message:2|Audio|3",
                kind = MediaKind.Audio,
                path = file.absolutePath,
                title = "Secret",
                durationSeconds = 30,
                secret = true,
            )
        )
        assertFalse(EmbeddedTagsLyricsSource().supports(identity))
    }

    @Test
    fun readsAbsoluteYrcSegmentsFromAnEmbeddedTag() = runBlocking {
        val lyrics = "[1200,2200](1200,300,0)北 (1890,500,0)🎵 (2530,450,0)שלום"
        val result = fetchSyntheticTag("absolute-yrc.mp3", lyrics)
        val line = result.document.lines.single()
        assertEquals(LyricsSyncMode.WordSynced, result.document.syncMode)
        assertEquals("北 🎵 שלום", line.text)
        assertEquals(1_200L, line.startMs)
        assertEquals(3_400L, line.endMs)
        assertEquals(listOf(1_200L to 1_500L, 1_890L to 2_390L, 2_530L to 2_980L), line.words.map {
            it.startMs to it.endMs
        })
        assertEquals("🎵 ", line.text.substring(line.words[1].startCharIndex, line.words[1].endCharIndexExclusive))
    }

    @Test
    fun readsRelativeKrcSegmentsPauseAndLanguageLayers() = runBlocking {
        val language = """{"content":[{"type":1,"lyricContent":[["Light"],[]]},{"type":0,"lyricContent":[["go","lu"]]}]}"""
        val encoded = java.util.Base64.getEncoder().encodeToString(language.toByteArray(Charsets.UTF_8))
        val lyrics = """
            [offset:100]
            [language:$encoded]
            [2500,800]<0,220,0>光<420,250,0>路
            [3500,350]
        """.trimIndent()
        val result = fetchSyntheticTag("relative-krc.mp3", lyrics)
        val (line, pause) = result.document.lines
        assertEquals(LyricsSyncMode.WordSynced, result.document.syncMode)
        assertEquals(2_600L, line.startMs)
        assertEquals(3_400L, line.endMs)
        assertEquals(listOf(2_600L to 2_820L, 3_020L to 3_270L), line.words.map {
            it.startMs to it.endMs
        })
        assertEquals("Light", line.translation)
        assertEquals("golu", line.romanization)
        assertTrue(pause.isInstrumental)
    }

    @Test
    fun malformedSegmentTimingFallsBackToAWholeLine() = runBlocking {
        val result = fetchSyntheticTag("malformed-krc.mp3", "[1000,250]<0,75,0>left <-5,450,0>right")
        assertEquals(LyricsSyncMode.LineSynced, result.document.syncMode)
        val line = result.document.lines.single()
        assertEquals("left right", line.text)
        assertTrue(line.words.isEmpty())
    }

    private suspend fun fetchSyntheticTag(name: String, raw: String): LyricsFetchResult.Found {
        val file = tempFolder.newFile(name)
        writeId3v2UsltMp3(file, raw)
        val item = PlaybackItem("local|embedded|$name", MediaKind.Audio, file.absolutePath, "Fixture", 30)
        return EmbeddedTagsLyricsSource().fetch(TrackIdentity.fromPlaybackItem(item)) as LyricsFetchResult.Found
    }

    private fun writeId3v2UsltMp3(file: File, lyrics: String) {
        val textBytes = lyrics.toByteArray(StandardCharsets.UTF_8)
        val frameBody = ByteArrayOutputStream().apply {
            write(3) // UTF-8
            write("eng".toByteArray(StandardCharsets.ISO_8859_1))
            write(0) // Empty content descriptor
            write(textBytes)
        }.toByteArray()

        val frameHeader = byteArrayOf(
            'U'.code.toByte(), 'S'.code.toByte(), 'L'.code.toByte(), 'T'.code.toByte(),
            ((frameBody.size shr 24) and 0xFF).toByte(),
            ((frameBody.size shr 16) and 0xFF).toByte(),
            ((frameBody.size shr 8) and 0xFF).toByte(),
            (frameBody.size and 0xFF).toByte(),
            0, 0,
        )
        val tagSize = frameHeader.size + frameBody.size
        val id3Header = byteArrayOf(
            'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(),
            3, 0, 0,
            ((tagSize shr 21) and 0x7F).toByte(),
            ((tagSize shr 14) and 0x7F).toByte(),
            ((tagSize shr 7) and 0x7F).toByte(),
            (tagSize and 0x7F).toByte(),
        )
        file.outputStream().use { out ->
            out.write(id3Header)
            out.write(frameHeader)
            out.write(frameBody)
            out.write(ByteArray(32))
        }
    }
}
