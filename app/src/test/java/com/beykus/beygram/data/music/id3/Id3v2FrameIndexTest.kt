package com.beykus.beygram.data.music.id3

import android.app.Application
import android.graphics.Bitmap
import com.beykus.beygram.data.lyrics.EmbeddedTagsLyricsSource
import com.beykus.beygram.domain.lyrics.LyricsFetchResult
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.music.TrackIdentity
import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.ui.screens.playback.loadTrackArtwork
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Id3v2FrameIndexTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Before
    fun clearIndex() {
        Id3v2FrameIndexCache.resetForTest()
    }

    @Test
    fun oneStructureParseFeedsV23ArtworkAndLyrics() = runBlocking {
        val file = tempFolder.newFile("joint-v23.mp3")
        writeTaggedMp3(
            file = file,
            version = 3,
            cover = png(2),
            lyrics = "[00:01.00]Tag line one\n[00:02.00]Tag line two",
        )

        val artwork = requireNotNull(loadTrackArtwork(null, file.absolutePath))
        assertEquals(2, artwork.width)
        assertEquals(2, artwork.height)

        val found = fetchLyrics(file)
        assertEquals("Tag line one", found.document.lines.first().text)
        val index = requireNotNull(indexFor(file))
        assertEquals(3, index.version)
        assertNotNull(index.first("APIC"))
        assertEquals(1, index.all("USLT").size)
        assertEquals(1, Id3v2FrameIndexCache.parseCountForTest)
    }

    @Test
    fun oneStructureParseFeedsV24Utf16ArtworkAndLyrics() = runBlocking {
        val file = tempFolder.newFile("joint-v24.mp3")
        writeTaggedMp3(
            file = file,
            version = 4,
            cover = png(3),
            lyrics = "[00:01.00]Тег строка",
            encoding = 1,
        )

        val artwork = requireNotNull(loadTrackArtwork(null, file.absolutePath))
        assertEquals(3, artwork.width)

        val found = fetchLyrics(file)
        assertEquals("Тег строка", found.document.lines.single().text)
        val index = requireNotNull(indexFor(file))
        assertEquals(4, index.version)
        assertNotNull(index.first("APIC"))
        assertEquals(1, index.all("USLT").size)
        assertEquals(1, Id3v2FrameIndexCache.parseCountForTest)
    }

    @Test
    fun fileVersionChangeInvalidatesOldPositions() = runBlocking {
        val file = tempFolder.newFile("versioned.mp3")
        writeTaggedMp3(
            file = file,
            version = 3,
            cover = png(1),
            lyrics = "[00:01.00]First version",
        )
        assertEquals(1, loadTrackArtwork(null, file.absolutePath)!!.width)
        assertEquals("First version", fetchLyrics(file).document.lines.single().text)
        assertEquals(1, Id3v2FrameIndexCache.parseCountForTest)

        writeTaggedMp3(
            file = file,
            version = 3,
            cover = png(4),
            lyrics = "[00:02.00]Second version with different bytes",
        )
        file.setLastModified(file.lastModified() + 2_000L)

        assertEquals(4, loadTrackArtwork(null, file.absolutePath)!!.width)
        assertEquals(
            "Second version with different bytes",
            fetchLyrics(file).document.lines.single().text,
        )
        assertEquals(2, Id3v2FrameIndexCache.parseCountForTest)
    }

    @Test
    fun accountScopedEntriesRepeatWithoutCrossingAccounts() = runBlocking {
        val legacy = accountFile("tdlib/files/legacy.mp3")
        val secondary = accountFile("tdlib-accounts/a-secondary/files/secondary.mp3")
        writeTaggedMp3(legacy, version = 3, cover = byteArrayOf(9, 9, 9, 9), lyrics = "[00:01.00]Legacy line")
        writeTaggedMp3(secondary, version = 3, cover = byteArrayOf(9, 9, 9, 9), lyrics = "[00:01.00]Second line")
        secondary.setLastModified(legacy.lastModified())

        assertEquals(legacy.length(), secondary.length())
        assertEquals("account:legacy", Id3FileScope.of(legacy))
        assertEquals("account:a-secondary", Id3FileScope.of(secondary))

        assertEquals("Legacy line", fetchLyrics(legacy).document.lines.single().text)
        assertEquals("Second line", fetchLyrics(secondary).document.lines.single().text)
        // Repeats inside each scope are cache hits and never return the other account's text.
        assertEquals("Legacy line", fetchLyrics(legacy).document.lines.single().text)
        assertEquals("Second line", fetchLyrics(secondary).document.lines.single().text)
        assertEquals(2, Id3v2FrameIndexCache.parseCountForTest)
    }

    @Test
    fun atomicReplacementWithSameLengthAndMtimeRejectsStaleHandleOffsets() = runBlocking {
        val file = tempFolder.newFile("replaced.mp3")
        writeTaggedMp3(
            file,
            version = 3,
            cover = png(3, 0xFF336699.toInt()),
            lyrics = "[00:01.00]First line",
            coverFirst = true,
        )
        val length = file.length()
        val mtime = file.lastModified()

        RandomAccessFile(file, "r").use { oldHandle ->
            val oldIndex = requireNotNull(indexFor(oldHandle, file))
            val oldUslt = requireNotNull(oldIndex.first("USLT"))

            val replacement = tempFolder.newFile("replacement.mp3")
            writeTaggedMp3(
                replacement,
                version = 3,
                cover = png(2, 0xFF993366.toInt()),
                lyrics = "[00:01.00]Other line",
                coverFirst = false,
            )
            // The smaller cover and different frame order still fit in the same file length.
            assertTrue(replacement.length() <= length)
            RandomAccessFile(replacement, "rw").use { it.setLength(length) }
            assertEquals(length, replacement.length())
            replacement.setLastModified(mtime)
            Files.move(
                replacement.toPath(),
                file.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
            assertEquals(length, file.length())
            assertEquals(mtime, file.lastModified())

            RandomAccessFile(file, "r").use { newHandle ->
                val newIndex = requireNotNull(indexFor(newHandle, file))
                assertNotSame(oldIndex, newIndex)
                val newUslt = requireNotNull(newIndex.first("USLT"))
                newHandle.seek(newUslt.offset)
                val newBody = ByteArray(newUslt.size).also { newHandle.readFully(it) }
                assertTrue(String(newBody, StandardCharsets.UTF_8).contains("Other line"))
            }

            // The old handle still points at the old inode: it must be indexed against its own frame headers.
            val oldAgain = requireNotNull(indexFor(oldHandle, file))
            val oldAgainUslt = requireNotNull(oldAgain.first("USLT"))
            oldHandle.seek(oldAgainUslt.offset)
            val oldBody = ByteArray(oldAgainUslt.size).also { oldHandle.readFully(it) }
            assertTrue(String(oldBody, StandardCharsets.UTF_8).contains("First line"))
            assertEquals(oldUslt.offset, oldAgainUslt.offset)
        }

        // Public readers keep the exact cover and text of the replacement file.
        val artwork = requireNotNull(loadTrackArtwork(null, file.absolutePath))
        assertEquals(2, artwork.width)
        assertEquals(2, artwork.height)
        assertEquals("Other line", fetchLyrics(file).document.lines.single().text)
    }

    @Test
    fun aSameSizeReplacementCanAddLyricsInsideFormerTagPadding() = runBlocking {
        val file = tempFolder.newFile("padding-reused.mp3")
        val replacement = tempFolder.newFile("padding-replacement.mp3")
        writeFixedSizeTag(file, lyrics = null)
        writeFixedSizeTag(replacement, lyrics = "[00:01.00]Lyrics in former padding")
        assertEquals(file.length(), replacement.length())
        val mtime = file.lastModified()
        assertTrue(replacement.setLastModified(mtime))

        RandomAccessFile(file, "r").use { oldHandle ->
            val oldIndex = requireNotNull(indexFor(oldHandle, file))
            assertNull(oldIndex.first("USLT"))
            Files.move(replacement.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            assertEquals(mtime, file.lastModified())

            RandomAccessFile(file, "r").use { replacementHandle ->
                assertTrue(!oldIndex.matches(replacementHandle))
                assertNotNull(requireNotNull(indexFor(replacementHandle, file)).first("USLT"))
            }
            // Not a stale negative lyrics lookup: use the actual reader on the new inode.
            assertEquals("Lyrics in former padding", fetchLyrics(file).document.lines.single().text)
            assertTrue(oldIndex.matches(oldHandle))
            assertNull(requireNotNull(indexFor(oldHandle, file)).first("USLT"))
        }
    }

    @Test
    fun alteredFrameLayoutFlagsInvalidateTheIndexButPreserveLegacyRead() = runBlocking {
        val file = tempFolder.newFile("frame-flags.mp3")
        writeFixedSizeTag(file, lyrics = "[00:01.00]Unchanged content")
        val index = requireNotNull(indexFor(file))
        val lyrics = requireNotNull(index.first("USLT"))
        RandomAccessFile(file, "rw").use { out ->
            out.seek(lyrics.offset - 1L)
            out.write(0x20) // ID3v2.3 grouping identity shifts the interpretation of the frame body.
            assertTrue(!index.matches(out))
        }
        assertNull(indexFor(file))
        // Legacy behaviour is deliberately unchanged even for this malformed synthetic fixture.
        assertEquals("Unchanged content", fetchLyrics(file).document.lines.single().text)
    }

    @Test
    fun extendedHeaderKeepsLegacyLyricsAndArtworkBehaviour() = runBlocking {
        val file = tempFolder.newFile("extended-header.mp3")
        writeTaggedMp3(
            file = file,
            version = 3,
            cover = png(2),
            lyrics = "[00:01.00]Legacy extended header",
            flags = 0x40,
            extendedHeader = true,
        )

        // The shared index is not used for an extended header; the old readers keep their behaviour.
        assertNull(loadTrackArtwork(null, file.absolutePath))
        assertEquals("Legacy extended header", fetchLyrics(file).document.lines.single().text)
    }

    @Test
    fun legacyFallbackKeepsArtworkAndLyricsForAnUnsupportedFrame() = runBlocking {
        val indexed = tempFolder.newFile("indexed.mp3")
        val legacy = tempFolder.newFile("legacy.mp3")
        val cover = png(2)
        val lyrics = "[00:01.00]Fallback line"
        writeTaggedMp3(indexed, version = 3, cover = cover, lyrics = lyrics)
        writeTaggedMp3(legacy, version = 3, cover = cover, lyrics = lyrics, invalidTrailingFrame = true)

        val indexedArtwork = requireNotNull(loadTrackArtwork(null, indexed.absolutePath))
        val legacyArtwork = requireNotNull(loadTrackArtwork(null, legacy.absolutePath))
        assertEquals(indexedArtwork.width, legacyArtwork.width)
        assertEquals(
            fetchLyrics(indexed).document.lines.single().text,
            fetchLyrics(legacy).document.lines.single().text,
        )
        assertNotNull(indexFor(indexed))
        assertNull(indexFor(legacy))
    }

    @Test
    fun indexEntriesAreBounded() {
        repeat(12) { index ->
            val file = tempFolder.newFile("bounded-$index.mp3")
            writeTaggedMp3(
                file = file,
                version = 3,
                cover = byteArrayOf(1, 2, 3),
                lyrics = "[00:01.00]Line $index",
            )
            assertNotNull(indexFor(file))
        }

        assertTrue(Id3v2FrameIndexCache.sizeForTest() <= 8)
    }

    private fun indexFor(file: File): Id3v2FrameIndex? =
        RandomAccessFile(file, "r").use { Id3v2FrameIndexCache.indexFor(it, file) }

    private fun indexFor(input: RandomAccessFile, file: File): Id3v2FrameIndex? =
        Id3v2FrameIndexCache.indexFor(input, file)

    private fun accountFile(relativePath: String): File {
        val file = File(tempFolder.root, relativePath)
        file.parentFile.mkdirs()
        file.createNewFile()
        return file
    }

    private suspend fun fetchLyrics(file: File): LyricsFetchResult.Found {
        val item = PlaybackItem(
            key = "local|legacy|${file.absolutePath}",
            kind = MediaKind.Audio,
            path = file.absolutePath,
            title = "Fixture",
            durationSeconds = 30,
        )
        return EmbeddedTagsLyricsSource().fetch(TrackIdentity.fromPlaybackItem(item)) as LyricsFetchResult.Found
    }

    private fun writeTaggedMp3(
        file: File,
        version: Int,
        cover: ByteArray,
        lyrics: String,
        encoding: Int = 3,
        flags: Int = 0,
        extendedHeader: Boolean = false,
        invalidTrailingFrame: Boolean = false,
        coverFirst: Boolean = true,
    ) {
        val tagBody = ByteArrayOutputStream().apply {
            if (extendedHeader) {
                check(version == 3)
                // v2.3 extended header: size (6), flags (2) and padding size (4), excluding the size field.
                write(byteArrayOf(0, 0, 0, 6, 0, 0, 0, 0, 0, 0))
            }
            writeFrame(version, "TIT2", byteArrayOf(3) + "Fixture".toByteArray(StandardCharsets.UTF_8))
            if (coverFirst) {
                writeFrame(version, "APIC", apicBody(cover))
                writeFrame(version, "USLT", usltBody(lyrics, encoding))
            } else {
                writeFrame(version, "USLT", usltBody(lyrics, encoding))
                writeFrame(version, "APIC", apicBody(cover))
            }
            if (invalidTrailingFrame) {
                // A non-alphanumeric frame id keeps this tag on the legacy readers after APIC and USLT were seen.
                writeFrame(version, "\u0001BAD", byteArrayOf(0x55))
            }
            write(ByteArray(24))
        }.toByteArray()

        val header = ByteArrayOutputStream().apply {
            write('I'.code)
            write('D'.code)
            write('3'.code)
            write(version)
            write(0)
            write(flags)
            write(syncSafe(tagBody.size))
        }.toByteArray()

        file.outputStream().use { output ->
            output.write(header)
            output.write(tagBody)
            output.write(ByteArray(64))
        }
    }

    private fun writeFixedSizeTag(file: File, lyrics: String?) {
        val frames = ByteArrayOutputStream().apply {
            writeFrame(3, "TIT2", byteArrayOf(3) + "Same title".toByteArray(StandardCharsets.UTF_8))
            if (lyrics != null) writeFrame(3, "USLT", usltBody(lyrics, 3))
        }.toByteArray()
        require(frames.size < 128)
        file.writeBytes(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0) +
            syncSafe(128) + frames.copyOf(128) + ByteArray(64))
    }

    private fun ByteArrayOutputStream.writeFrame(version: Int, id: String, body: ByteArray) {
        check(id.length == 4)
        write(id.toByteArray(StandardCharsets.US_ASCII))
        if (version == 4) {
            write(syncSafe(body.size))
        } else {
            write(byteArrayOf(
                ((body.size shr 24) and 0xFF).toByte(),
                ((body.size shr 16) and 0xFF).toByte(),
                ((body.size shr 8) and 0xFF).toByte(),
                (body.size and 0xFF).toByte(),
            ))
        }
        write(0)
        write(0)
        write(body)
    }

    private fun apicBody(cover: ByteArray): ByteArray = ByteArrayOutputStream().apply {
        write(0) // ISO-8859-1
        write("image/png".toByteArray(StandardCharsets.US_ASCII))
        write(0)
        write(3) // Front cover
        write(0) // Empty description
        write(cover)
    }.toByteArray()

    private fun usltBody(lyrics: String, encoding: Int): ByteArray = ByteArrayOutputStream().apply {
        write(encoding)
        write("eng".toByteArray(StandardCharsets.US_ASCII))
        if (encoding == 1 || encoding == 2) {
            write(0)
            write(0) // Two-byte descriptor terminator
            write(
                if (encoding == 1) lyrics.toByteArray(Charsets.UTF_16)
                else lyrics.toByteArray(Charsets.UTF_16BE)
            )
        } else {
            write(0) // One-byte descriptor terminator
            write(
                if (encoding == 0) lyrics.toByteArray(StandardCharsets.ISO_8859_1)
                else lyrics.toByteArray(StandardCharsets.UTF_8)
            )
        }
    }.toByteArray()

    private fun syncSafe(value: Int): ByteArray = byteArrayOf(
        ((value shr 21) and 0x7F).toByte(),
        ((value shr 14) and 0x7F).toByte(),
        ((value shr 7) and 0x7F).toByte(),
        (value and 0x7F).toByte(),
    )

    private fun png(side: Int, color: Int = 0xFF336699.toInt()): ByteArray {
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        return ByteArrayOutputStream().use { output ->
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
            output.toByteArray()
        }.also { bitmap.recycle() }
    }
}
