package com.beykus.beygram.data.export

import com.beykus.beygram.domain.model.ChatExportFormat
import com.beykus.beygram.domain.model.ChatExportPhase
import com.beykus.beygram.domain.model.ChatExportProgress
import com.beykus.beygram.domain.model.ChatExportRequest
import com.beykus.beygram.domain.model.ChatExportTarget
import com.beykus.beygram.domain.model.MediaKind
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChatExportStreamerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private class RecordingTarget : ChatExportTarget {
        var closed = false
        val bytes = object : ByteArrayOutputStream() {
            override fun close() {
                closed = true
                super.close()
            }
        }
        var discardCalls = 0

        override suspend fun openOutput(): OutputStream = bytes
        override suspend fun discard() {
            discardCalls++
        }
    }

    private object NoMediaProvider : ChatExportMediaProvider {
        override suspend fun open(media: ChatExportMedia): InputStream? = null
    }

    private class FakeSource(
        private val pages: List<ChatExportPage>,
        private val failOnCursor: Long? = null
    ) : ChatExportPageSource {
        override suspend fun page(beforeMessageId: Long, limit: Int): ChatExportPage {
            if (beforeMessageId == failOnCursor) throw CancellationException("cancelled by test")
            if (beforeMessageId == 0L) return pages.firstOrNull() ?: ChatExportPage(emptyList(), 0, false)
            val previousIndex = pages.indexOfFirst { it.nextBeforeMessageId == beforeMessageId }
            return pages.getOrElse(previousIndex + 1) { ChatExportPage(emptyList(), 0, false) }
        }
    }

    private fun message(id: Long, date: Long, text: String = "message $id", canBeSaved: Boolean = true) =
        ChatExportMessage(
            id = id,
            dateSeconds = date,
            isOutgoing = id % 2L == 0L,
            senderId = 10L,
            senderName = "Sender",
            text = text,
            canBeSaved = canBeSaved
        )

    private fun page(messages: List<ChatExportMessage>, next: Long, more: Boolean) =
        ChatExportPage(messages, next, more)

    private fun chat() = ChatExportChat(1L, "Project", "group")

    @Test fun `streams bounded pages into valid json and reports progress`() = runBlocking {
        val target = RecordingTarget()
        val source = FakeSource(
            listOf(
                page(listOf(message(3, 300), message(2, 200)), 2, true),
                page(listOf(message(1, 100)), 0, false)
            )
        )
        val progress = mutableListOf<ChatExportProgress>()
        val summary = ChatExportStreamer(target, source, NoMediaProvider).export(
            chat = chat(),
            request = ChatExportRequest(format = ChatExportFormat.Json, accountLabel = "Me"),
            onProgress = { progress += it },
            totalMessages = 3
        )

        assertEquals(3, summary.messages)
        assertEquals(0, target.discardCalls)
        assertTrue(target.closed)
        assertEquals(3, progress.filter { it.phase == ChatExportPhase.Messages }.maxOf { it.messagesWritten })
        val json = JSONObject(String(target.bytes.toByteArray(), Charsets.UTF_8))
        assertEquals(3, json.getJSONArray("messages").length())
        assertEquals("Me", json.getString("sourceAccount"))
        assertEquals(3, json.getJSONObject("summary").getInt("messages"))
    }

    @Test fun `date range is applied locally and stops at the old boundary`() = runBlocking {
        val target = RecordingTarget()
        val source = FakeSource(
            listOf(
                page(listOf(message(4, 300), message(3, 200)), 3, true),
                page(listOf(message(2, 100), message(1, 50)), 0, false)
            )
        )
        val summary = ChatExportStreamer(target, source, NoMediaProvider).export(
            chat = chat(),
            request = ChatExportRequest(fromDateSeconds = 100L, toDateSeconds = 250L),
            onProgress = {}
        )

        assertEquals(2, summary.messages)
        assertEquals(0, target.discardCalls)
        val json = JSONObject(String(target.bytes.toByteArray(), Charsets.UTF_8))
        val messages = json.getJSONArray("messages")
        assertEquals(2, messages.length())
        assertEquals(200L, messages.getJSONObject(0).getLong("date"))
        assertEquals(100L, messages.getJSONObject(1).getLong("date"))
    }

    @Test fun `save restricted messages are omitted and counted`() = runBlocking {
        val target = RecordingTarget()
        val source = FakeSource(
            listOf(page(listOf(message(2, 200, canBeSaved = false), message(1, 100)), 0, false))
        )
        val summary = ChatExportStreamer(target, source, NoMediaProvider).export(
            chat = chat(),
            request = ChatExportRequest(),
            onProgress = {}
        )

        assertEquals(1, summary.messages)
        assertEquals(1, summary.skippedSaveRestricted)
        val json = JSONObject(String(target.bytes.toByteArray(), Charsets.UTF_8))
        assertEquals(1, json.getJSONArray("messages").length())
        assertEquals(1, json.getJSONObject("summary").getInt("skippedSaveRestricted"))
    }

    @Test fun `html export escapes message text and stays a complete document`() = runBlocking {
        val target = RecordingTarget()
        val source = FakeSource(listOf(page(listOf(message(1, 100, "<b>& \"quoted\"")), 0, false)))
        ChatExportStreamer(target, source, NoMediaProvider).export(
            chat = chat(),
            request = ChatExportRequest(format = ChatExportFormat.Html, accountLabel = "Me"),
            onProgress = {}
        )

        val html = String(target.bytes.toByteArray(), Charsets.UTF_8)
        assertTrue(html.startsWith("<!doctype html>"))
        assertTrue(html.contains("&lt;b&gt;&amp; &quot;quoted&quot;"))
        assertFalse(html.contains("<b>& \"quoted\""))
        assertTrue(html.contains("Source account: Me"))
    }

    @Test fun `media export is a zip with a streamed media entry`() = runBlocking {
        val target = RecordingTarget()
        val media = ChatExportMedia(MediaKind.Photo, 7, "", "image/jpeg", size = 3)
        val message = message(1, 100).copy(media = media)
        val source = FakeSource(listOf(page(listOf(message), 0, false)))
        val provider = object : ChatExportMediaProvider {
            override suspend fun open(media: ChatExportMedia) = ByteArrayInputStream(byteArrayOf(1, 2, 3))
        }
        val progress = mutableListOf<ChatExportProgress>()

        val summary = ChatExportStreamer(target, source, provider).export(
            chat = chat(),
            request = ChatExportRequest(includeMedia = true),
            onProgress = { progress += it }
        )

        assertEquals(1, summary.mediaFiles)
        assertTrue(progress.any { it.phase == ChatExportPhase.Messages && it.mediaCopied == 1 })
        val entries = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(target.bytes.toByteArray())).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries[entry.name] = zip.readBytes()
            }
        }
        assertEquals(setOf("media/1_photo.jpg", "messages.json"), entries.keys)
        assertEquals(listOf<Byte>(1, 2, 3), entries.getValue("media/1_photo.jpg").toList())
        val json = JSONObject(String(entries.getValue("messages.json"), Charsets.UTF_8))
        assertEquals("media/1_photo.jpg", json.getJSONArray("messages").getJSONObject(0).getJSONObject("media").getString("exportedPath"))
    }

    @Test fun `cancellation closes the stream and discards the incomplete target`() = runBlocking {
        val target = RecordingTarget()
        val source = FakeSource(listOf(page(listOf(message(1, 100)), 1, true)), failOnCursor = 1)
        val failure = try {
            ChatExportStreamer(target, source, NoMediaProvider).export(
                chat = chat(),
                request = ChatExportRequest(),
                onProgress = {}
            )
            null
        } catch (cancelled: CancellationException) {
            cancelled
        }

        assertNotNull(failure)
        assertTrue(target.closed)
        assertEquals(1, target.discardCalls)
    }

    @Test fun `media provider that cannot open a file keeps metadata only`() = runBlocking {
        val target = RecordingTarget()
        val media = ChatExportMedia(MediaKind.Document, 8, "report.pdf", "application/pdf", size = 20)
        val source = FakeSource(listOf(page(listOf(message(1, 100).copy(media = media)), 0, false)))
        val summary = ChatExportStreamer(target, source, NoMediaProvider).export(
            chat = chat(),
            request = ChatExportRequest(includeMedia = true),
            onProgress = {}
        )

        assertEquals(0, summary.mediaFiles)
        assertEquals(1, summary.skippedMedia)
        val entries = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(target.bytes.toByteArray())).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries[entry.name] = zip.readBytes()
            }
        }
        assertEquals(setOf("messages.json"), entries.keys)
        val json = JSONObject(String(entries.getValue("messages.json"), Charsets.UTF_8))
        assertTrue(json.getJSONArray("messages").getJSONObject(0).getJSONObject("media").isNull("exportedPath"))
    }

    /** Records the cursor of every page request, so a test can tell one pass over the history from two. */
    private class RecordingSource(private val inner: ChatExportPageSource) : ChatExportPageSource {
        val cursors = mutableListOf<Long>()

        override suspend fun page(beforeMessageId: Long, limit: Int): ChatExportPage {
            cursors += beforeMessageId
            return inner.page(beforeMessageId, limit)
        }
    }

    private fun zipEntries(bytes: ByteArray): List<Pair<String, ByteArray>> {
        val entries = mutableListOf<Pair<String, ByteArray>>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries += entry.name to zip.readBytes()
            }
        }
        return entries
    }

    /** Two history pages with one photo on the newest message; the photo is copied when that message is reached. */
    private suspend fun mediaExport(
        documentBufferBytes: Int,
        spoolDirectory: File? = null,
        spoolBudget: Long = CHAT_EXPORT_DOCUMENT_SPOOL_BYTES,
    ): Pair<List<Pair<String, ByteArray>>, RecordingSource> {
        val target = RecordingTarget()
        val media = ChatExportMedia(MediaKind.Photo, 7, "", "image/jpeg", size = 3)
        val source = RecordingSource(
            FakeSource(
                listOf(
                    page(listOf(message(3, 300).copy(media = media), message(2, 200)), 2, true),
                    page(listOf(message(1, 100)), 0, false)
                )
            )
        )
        val provider = object : ChatExportMediaProvider {
            override suspend fun open(media: ChatExportMedia) = ByteArrayInputStream(byteArrayOf(1, 2, 3))
        }
        ChatExportStreamer(target, source, provider, documentBufferBytes, spoolDirectory, spoolBudget).export(
            chat = chat(),
            request = ChatExportRequest(includeMedia = true),
            onProgress = {}
        )
        return zipEntries(target.bytes.toByteArray()) to source
    }

    @Test fun `media export walks the history once`() = runBlocking {
        val (entries, source) = mediaExport(CHAT_EXPORT_DOCUMENT_BUFFER_BYTES)

        assertEquals(listOf(0L, 2L), source.cursors)
        assertEquals(listOf("media/3_photo.jpg", "messages.json"), entries.map { it.first })
        val messages = JSONObject(String(entries.last().second, Charsets.UTF_8)).getJSONArray("messages")
        assertEquals(3L, messages.getJSONObject(0).getLong("id"))
        assertEquals("media/3_photo.jpg", messages.getJSONObject(0).getJSONObject("media").getString("exportedPath"))
    }

    @Test fun `a document over the memory budget spills privately and keeps one history pass`() = runBlocking {
        val inMemorySpool = tempFolder.newFolder("in-memory-spool")
        val spilledSpool = tempFolder.newFolder("spilled-spool")
        val (inMemory, inMemorySource) = mediaExport(CHAT_EXPORT_DOCUMENT_BUFFER_BYTES, inMemorySpool)
        val (spilled, spilledSource) = mediaExport(documentBufferBytes = 16, spoolDirectory = spilledSpool)

        assertEquals(listOf(0L, 2L), inMemorySource.cursors)
        assertEquals(listOf(0L, 2L), spilledSource.cursors)
        assertEquals(listOf("media/3_photo.jpg", "messages.json"), spilled.map { it.first })
        assertEquals(listOf<Byte>(1, 2, 3), spilled.first().second.toList())
        val expected = JSONObject(String(inMemory.last().second, Charsets.UTF_8)).getJSONArray("messages").toString()
        val actual = JSONObject(String(spilled.last().second, Charsets.UTF_8)).getJSONArray("messages").toString()
        assertEquals(expected, actual)
        assertTrue(inMemorySpool.listFiles().isNullOrEmpty())
        assertTrue(spilledSpool.listFiles().isNullOrEmpty())
    }

    @Test fun `a spilled html document keeps the message order of the single walk`() = runBlocking {
        val spool = tempFolder.newFolder("html-spool")
        val target = RecordingTarget()
        val source = RecordingSource(
            FakeSource(
                listOf(
                    page(listOf(message(3, 300, "third & <tag>"), message(2, 200, "second")), 2, true),
                    page(listOf(message(1, 100, "first")), 0, false)
                )
            )
        )
        val summary = ChatExportStreamer(
            target = target,
            source = source,
            mediaProvider = NoMediaProvider,
            documentBufferBytes = 16,
            documentSpoolDirectory = spool
        ).export(
            chat = chat(),
            request = ChatExportRequest(format = ChatExportFormat.Html, includeMedia = true, accountLabel = "Me"),
            onProgress = {}
        )

        assertEquals(3, summary.messages)
        assertEquals(listOf(0L, 2L), source.cursors)
        val entries = zipEntries(target.bytes.toByteArray())
        assertEquals(listOf("messages.html"), entries.map { it.first })
        val html = String(entries.single().second, Charsets.UTF_8)
        assertTrue(html.startsWith("<!doctype html>"))
        assertTrue(html.contains("third &amp; &lt;tag&gt;"))
        val third = html.indexOf("third &amp; &lt;tag&gt;")
        val second = html.indexOf("second")
        val first = html.indexOf("first")
        assertTrue(third in 0 until second)
        assertTrue(second in 0 until first)
        assertTrue(html.trimEnd().endsWith("</html>"))
        assertTrue(spool.listFiles().isNullOrEmpty())
    }

    @Test fun `cancelling a spilled export removes the temp document and discards the target`() = runBlocking {
        val spool = tempFolder.newFolder("cancel-spool")
        val target = RecordingTarget()
        val source = RecordingSource(
            FakeSource(
                listOf(
                    page(
                        listOf(message(2, 200, "newest ".repeat(100)), message(1, 100, "older ".repeat(100))),
                        next = 1L,
                        more = true
                    )
                ),
                failOnCursor = 1
            )
        )
        val failure = try {
            ChatExportStreamer(
                target = target,
                source = source,
                mediaProvider = NoMediaProvider,
                documentBufferBytes = 16,
                documentSpoolDirectory = spool
            ).export(
                chat = chat(),
                request = ChatExportRequest(includeMedia = true),
                onProgress = {}
            )
            null
        } catch (cancelled: CancellationException) {
            cancelled
        }

        assertNotNull(failure)
        assertEquals(listOf(0L, 1L), source.cursors)
        assertTrue(target.closed)
        assertEquals(1, target.discardCalls)
        assertTrue(spool.listFiles().isNullOrEmpty())
    }

    @Test fun `an active spill has no name before close and still returns exact bytes`() = runBlocking {
        val directory = tempFolder.newFolder("active-spool")
        val expected = "synthetic local export ü🙂".toByteArray(Charsets.UTF_8)
        DocumentBuffer(3, directory, 1024).use { rendered ->
            rendered.write(expected, 0, 3)
            rendered.write(expected, 3, expected.size - 3)
            assertFalse(rendered.overflowed)
            assertTrue(directory.listFiles().isNullOrEmpty())
            val output = ByteArrayOutputStream()
            rendered.writeTo(output)
            assertArrayEquals(expected, output.toByteArray())
        }
        assertTrue(directory.listFiles().isNullOrEmpty())
    }

    @Test fun `spool cap or unavailable directory replays only the document without changing output`() = runBlocking {
        val bounded = tempFolder.newFolder("bounded-spool")
        val invalid = tempFolder.newFile("not-a-spool-directory")
        val (baseline, _) = mediaExport(CHAT_EXPORT_DOCUMENT_BUFFER_BYTES)
        for ((directory, limit) in listOf(bounded to 32L, invalid to 1024L, null to 1024L)) {
            val (entries, source) = mediaExport(16, directory, limit)
            assertEquals(listOf(0L, 2L, 0L, 2L), source.cursors)
            assertEquals(baseline.map { it.first }, entries.map { it.first })
            assertArrayEquals(baseline.first().second, entries.first().second)
            fun stableDocument(bytes: ByteArray) = JSONObject(String(bytes, Charsets.UTF_8)).apply {
                remove("exportedAt")
            }.toString()
            assertEquals(stableDocument(baseline.last().second), stableDocument(entries.last().second))
        }
        assertTrue(bounded.listFiles().isNullOrEmpty())
        assertEquals(0L, invalid.length())
    }

    @Test fun `media progress keeps the message count of the walk`() = runBlocking {
        val media = ChatExportMedia(MediaKind.Photo, 7, "", "image/jpeg", size = 3)
        val source = FakeSource(
            listOf(
                page(listOf(message(3, 300), message(2, 200)), 2, true),
                page(listOf(message(1, 100).copy(media = media)), 0, false)
            )
        )
        val provider = object : ChatExportMediaProvider {
            override suspend fun open(media: ChatExportMedia) = ByteArrayInputStream(byteArrayOf(1, 2, 3))
        }
        val progress = mutableListOf<ChatExportProgress>()
        ChatExportStreamer(RecordingTarget(), source, provider).export(
            chat = chat(),
            request = ChatExportRequest(includeMedia = true),
            onProgress = { progress += it }
        )

        // The copy of the photo happens after the first page was reported, so its event must carry that page's count.
        assertEquals(listOf(2, 2, 3), progress.filter { it.phase == ChatExportPhase.Messages }.map { it.messagesWritten })
        assertEquals(1, progress.count { it.phase == ChatExportPhase.Media })
    }

    /** A whole chat served newest first with the cursor semantics of the TDLib page source; resolves date bounds on request. */
    private class HistorySource(
        private val messages: List<ChatExportMessage>,
        private val resolvesDates: Boolean
    ) : ChatExportPageSource {
        val cursors = mutableListOf<Long>()

        override suspend fun page(beforeMessageId: Long, limit: Int): ChatExportPage {
            cursors += beforeMessageId
            val older = messages
                .filter { beforeMessageId == 0L || it.id < beforeMessageId }
                .sortedByDescending { it.id }
            val slice = older.take(limit)
            return ChatExportPage(slice, nextBeforeMessageId = slice.lastOrNull()?.id ?: 0L, hasMore = older.size > slice.size)
        }

        override suspend fun newestMessageAtOrBefore(dateSeconds: Long): ChatExportMessage? =
            if (resolvesDates) messages.filter { it.dateSeconds <= dateSeconds }.maxByOrNull { it.id } else null
    }

    private fun exportedIds(target: RecordingTarget): List<Long> {
        val exported = JSONObject(String(target.bytes.toByteArray(), Charsets.UTF_8)).getJSONArray("messages")
        return (0 until exported.length()).map { exported.getJSONObject(it).getLong("id") }
    }

    @Test fun `date bound starts the walk at the newest message before it`() = runBlocking {
        val target = RecordingTarget()
        val source = HistorySource((1L..10L).map { message(it, it * 10) }, resolvesDates = true)
        val summary = ChatExportStreamer(target, source, NoMediaProvider).export(
            chat = chat(),
            request = ChatExportRequest(fromDateSeconds = 20L, toDateSeconds = 55L),
            onProgress = {}
        )

        assertEquals(listOf(5L), source.cursors)
        assertEquals(4, summary.messages)
        assertEquals(listOf(5L, 4L, 3L, 2L), exportedIds(target))
    }

    @Test fun `date bound keeps paging older history from its anchor`() = runBlocking {
        val target = RecordingTarget()
        val source = HistorySource((1L..250L).map { message(it, it * 10) }, resolvesDates = true)
        val summary = ChatExportStreamer(target, source, NoMediaProvider).export(
            chat = chat(),
            request = ChatExportRequest(toDateSeconds = 2_000L),
            onProgress = {}
        )

        assertEquals(listOf(200L, 100L), source.cursors)
        assertEquals(199, summary.messages)
    }

    @Test fun `date bound that cannot be resolved walks from the newest message as before`() = runBlocking {
        val target = RecordingTarget()
        val source = HistorySource((1L..10L).map { message(it, it * 10) }, resolvesDates = false)
        val summary = ChatExportStreamer(target, source, NoMediaProvider).export(
            chat = chat(),
            request = ChatExportRequest(fromDateSeconds = 20L, toDateSeconds = 55L),
            onProgress = {}
        )

        assertEquals(0L, source.cursors.first())
        assertEquals(4, summary.messages)
        assertEquals(listOf(5L, 4L, 3L, 2L), exportedIds(target))
    }
}
