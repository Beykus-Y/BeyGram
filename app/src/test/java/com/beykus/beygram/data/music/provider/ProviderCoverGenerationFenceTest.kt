package com.beykus.beygram.data.music.provider

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.rules.TemporaryFolder
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ProviderCoverGenerationFenceTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun queuedRequestClearedBeforePermitDoesNotOpenConnection() = runBlocking {
        val context = cacheContext()
        val opens = AtomicInteger()
        val downloadGate = Semaphore(1)
        downloadGate.acquire()
        val runtime = runtime(
            ioDispatcher = Dispatchers.Unconfined,
            downloadSlots = downloadGate,
            openConnection = { url -> opens.incrementAndGet(); FakeConnection(url, 200) },
        )
        ProviderCovers.clearForTest(context, runtime)

        val request = async(start = CoroutineStart.UNDISPATCHED) {
            ProviderCovers.fileForTest(context, URL_TEXT, runtime)
        }
        assertFalse(request.isCompleted) // Suspended at the real bounded-download semaphore.

        ProviderCovers.clearForTest(context, runtime)
        downloadGate.release()

        assertNull(request.await())
        assertEquals("stale queued work must not start HTTP", 0, opens.get())
        assertTrue(cacheDirectory(context).listFiles().isNullOrEmpty())
    }

    @Test
    fun cacheHitCannotRestoreResolvedMetadataAfterClear() = runBlocking {
        val context = cacheContext()
        val seedRuntime = runtime(openConnection = { url -> FakeConnection(url, 200) })
        ProviderCovers.clearForTest(context, seedRuntime)
        val cached = ProviderCovers.fileForTest(context, URL_TEXT, seedRuntime)!!
        assertEquals(cached.absolutePath, ProviderCovers.cachedPath(URL_TEXT))

        val cacheHitPaused = CountDownLatch(1)
        val releaseCacheHit = CountDownLatch(1)
        val hitRuntime = runtime(
            onBeforeCacheHitRemember = {
                cacheHitPaused.countDown()
                check(releaseCacheHit.await(TEST_TIMEOUT_SECONDS, TimeUnit.SECONDS))
            },
        )
        val hit = async(Dispatchers.IO) { ProviderCovers.fileForTest(context, URL_TEXT, hitRuntime) }
        await(cacheHitPaused)

        val clearStarted = CountDownLatch(1)
        val clearRuntime = runtime(onBeforeClear = { clearStarted.countDown() })
        val clear = async(Dispatchers.IO) { ProviderCovers.clearForTest(context, clearRuntime) }
        await(clearStarted)
        assertFalse("clear must serialize behind a cache-hit metadata update", completesWithin(clear))

        releaseCacheHit.countDown()
        assertEquals(cached, hit.await())
        clear.await()
        assertNull(ProviderCovers.cachedPath(URL_TEXT))
        assertFalse(cached.exists())
    }

    @Test
    fun clearBetweenRenameAndMetadataRememberLeavesNoFileOrPath() = runBlocking {
        val context = cacheContext()
        val resetRuntime = runtime()
        ProviderCovers.clearForTest(context, resetRuntime)
        val orphan = File(cacheDirectory(context), "abandoned.part").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(9))
        }
        val renameReached = CountDownLatch(1)
        val releaseRename = CountDownLatch(1)
        val partials = mutableListOf<File>()
        val runtime = runtime(
            onAfterRenameBeforeRemember = {
                renameReached.countDown()
                check(releaseRename.await(TEST_TIMEOUT_SECONDS, TimeUnit.SECONDS))
            },
            onPartialCreated = { partials += it },
            openConnection = { url -> FakeConnection(url, 200) },
        )

        val request = async(Dispatchers.IO) { ProviderCovers.fileForTest(context, URL_TEXT, runtime) }
        await(renameReached)
        assertFalse("first cache use reaps abandoned temp files", orphan.exists())
        val clearStarted = CountDownLatch(1)
        val clearRuntime = runtime(onBeforeClear = { clearStarted.countDown() })
        val clear = async(Dispatchers.IO) { ProviderCovers.clearForTest(context, clearRuntime) }
        await(clearStarted)
        assertFalse("clear must serialize behind rename plus resolved-path update", completesWithin(clear))

        releaseRename.countDown()
        val published = request.await()!!
        clear.await()
        assertNull(ProviderCovers.cachedPath(URL_TEXT))
        assertFalse(published.exists())
        assertEquals(1, partials.size)
        assertFalse("the renamed attempt temp file is gone", partials.single().exists())
    }

    @Test
    fun failureFromOldGenerationDoesNotPoisonNegativeCache() = runBlocking {
        val context = cacheContext()
        val responseStarted = CountDownLatch(1)
        val releaseFailure = CountDownLatch(1)
        val opens = AtomicInteger()
        val runtime = runtime(
            openConnection = { url ->
                if (opens.incrementAndGet() == 1) {
                    FakeConnection(url, 503, beforeResponse = {
                        responseStarted.countDown()
                        check(releaseFailure.await(TEST_TIMEOUT_SECONDS, TimeUnit.SECONDS))
                    })
                } else {
                    FakeConnection(url, 200)
                }
            },
        )
        ProviderCovers.clearForTest(context, runtime)

        val stale = async(Dispatchers.IO) { ProviderCovers.fileForTest(context, URL_TEXT, runtime) }
        await(responseStarted)
        ProviderCovers.clearForTest(context, runtime)
        releaseFailure.countDown()
        assertNull(stale.await())

        assertTrue("new generation must retry instead of honoring stale negative cache",
            ProviderCovers.fileForTest(context, URL_TEXT, runtime)?.isFile == true)
        assertEquals(2, opens.get())
    }

    @Test
    fun retriesUseDistinctPartFilesAndOldCleanupCannotDeleteNewResult() = runBlocking {
        val context = cacheContext()
        val responseStarted = CountDownLatch(1)
        val releaseResponse = CountDownLatch(1)
        val opens = AtomicInteger()
        val partials = mutableListOf<File>()
        val runtime = runtime(
            onPartialCreated = { synchronized(partials) { partials += it } },
            openConnection = { url ->
                if (opens.incrementAndGet() == 1) {
                    FakeConnection(url, 200, beforeResponse = {
                        responseStarted.countDown()
                        check(releaseResponse.await(TEST_TIMEOUT_SECONDS, TimeUnit.SECONDS))
                    })
                } else FakeConnection(url, 200)
            },
        )
        ProviderCovers.clearForTest(context, runtime)

        val oldRequest = async(Dispatchers.IO) { ProviderCovers.fileForTest(context, URL_TEXT, runtime) }
        await(responseStarted)
        ProviderCovers.clearForTest(context, runtime)
        val newRequest = async(Dispatchers.IO) { ProviderCovers.fileForTest(context, URL_TEXT, runtime) }
        releaseResponse.countDown()

        assertNull(oldRequest.await())
        val newFile = newRequest.await()!!
        assertTrue(newFile.isFile)
        assertEquals(2, opens.get())
        assertEquals(2, partials.size)
        assertNotEquals("new attempt must not share the old .part path", partials[0], partials[1])
        assertFalse(partials[0].exists())
        assertFalse(partials[1].exists())
        assertEquals(newFile.absolutePath, ProviderCovers.cachedPath(URL_TEXT))
    }

    @Test
    fun failedRenameAndRenameExceptionRemoveOnlyTheAttemptPart() = runBlocking {
        assertFailedRenameCleansAttemptPart { _, _ -> false }
        assertFailedRenameCleansAttemptPart { _, _ -> throw IOException("synthetic rename failure") }
    }

    @Test
    fun exceptionAfterRenameDoesNotDeletePublishedTarget() = runBlocking {
        val context = cacheContext()
        val runtime = runtime(
            onAfterRenameBeforeRemember = { throw IOException("synthetic metadata failure") },
            openConnection = { url -> FakeConnection(url, 200) },
        )
        ProviderCovers.clearForTest(context, runtime)

        assertNull(ProviderCovers.fileForTest(context, URL_TEXT, runtime))

        val files = cacheDirectory(context).listFiles().orEmpty()
        assertTrue(files.none { it.name.endsWith(".part") })
        assertEquals("published file remains; only the temp path is cleaned", 1, files.size)
        assertTrue(files.single().isFile)
    }

    @Test
    fun trimRemovingResolvedFileMakesNextLookupRedownload() = runBlocking {
        val context = cacheContext()
        val opens = AtomicInteger()
        val runtime = runtime(openConnection = { url -> opens.incrementAndGet(); FakeConnection(url, 200) })
        ProviderCovers.clearForTest(context, runtime)

        val first = ProviderCovers.fileForTest(context, URL_TEXT, runtime)!!
        assertEquals(first.absolutePath, ProviderCovers.cachedPath(URL_TEXT))

        ProviderCovers.trim(cacheDirectory(context), maxBytes = 0L)
        assertFalse("trim removes the least recently used cover", first.exists())

        val again = ProviderCovers.fileForTest(context, URL_TEXT, runtime)!!
        assertTrue(again.isFile)
        assertEquals(again.absolutePath, ProviderCovers.cachedPath(URL_TEXT))
        assertEquals("a stale resolved path must be fetched again, not returned", 2, opens.get())
    }

    @Test
    fun cacheLookupWaitsForPublishTrim() = runBlocking {
        val context = cacheContext()
        val seedRuntime = runtime(openConnection = { url -> FakeConnection(url, 200) })
        ProviderCovers.clearForTest(context, seedRuntime)
        val other = ProviderCovers.fileForTest(context, OTHER_URL, seedRuntime)!!

        val trimReached = CountDownLatch(1)
        val releaseTrim = CountDownLatch(1)
        val hitReached = CountDownLatch(1)
        val publishing = runtime(
            onBeforeTrim = {
                trimReached.countDown()
                check(releaseTrim.await(TEST_TIMEOUT_SECONDS, TimeUnit.SECONDS))
            },
            openConnection = { url -> FakeConnection(url, 200) },
        )
        val hitRuntime = runtime(onBeforeCacheHitRemember = { hitReached.countDown() })

        val download = async(Dispatchers.IO) { ProviderCovers.fileForTest(context, URL_TEXT, publishing) }
        await(trimReached)
        val hit = async(Dispatchers.IO) { ProviderCovers.fileForTest(context, OTHER_URL, hitRuntime) }
        assertFalse("cache lookup must wait for publication and trim", hitReached.await(200, TimeUnit.MILLISECONDS))
        assertFalse(hit.isCompleted)

        releaseTrim.countDown()
        assertTrue(download.await()?.isFile == true)
        assertEquals(other.absolutePath, hit.await()?.absolutePath)
        assertTrue(hitReached.await(TEST_TIMEOUT_SECONDS, TimeUnit.SECONDS))
    }

    @Test
    fun legacyUrlOnlyCoverMigratesToContentIdentityWithoutDownload() = runBlocking {
        val context = cacheContext()
        val runtime = runtime(openConnection = { error("migration must not download") })
        ProviderCovers.clearForTest(context, runtime)
        val bytes = "legacy cover".toByteArray()
        val urlKey = sha1(URL_TEXT)
        val legacy = File(cacheDirectory(context).apply { mkdirs() }, urlKey).apply { writeBytes(bytes) }
        assertTrue(legacy.isFile)

        val migrated = ProviderCovers.fileForTest(context, URL_TEXT, runtime)!!

        assertEquals(ProviderCovers.contentFileName(urlKey, bytes), migrated.name)
        assertFalse("the legacy file is renamed, not duplicated", legacy.exists())
        assertEquals(migrated.absolutePath, ProviderCovers.cachedPath(URL_TEXT))
    }

    @Test
    fun publishRemovesSupersededAndKeepsFreshUnrelatedCoverBelowBudget() = runBlocking {
        val context = cacheContext()
        val superseded = ProviderCovers.contentFileName(sha1(URL_TEXT), "superseded".toByteArray())
        val runtime = runtime(
            onAfterRenameBeforeRemember = {
                File(cacheDirectory(context), superseded).writeBytes("superseded".toByteArray())
            },
            openConnection = { url -> FakeConnection(url, 200) },
        )
        ProviderCovers.clearForTest(context, runtime)
        val directory = cacheDirectory(context).apply { mkdirs() }
        val unrelatedBytes = "unrelated".toByteArray()
        val unrelated = File(directory, ProviderCovers.contentFileName("b".repeat(40), unrelatedBytes)).apply {
            writeBytes(unrelatedBytes)
            assertTrue(setLastModified(1_000L))
        }

        val published = ProviderCovers.fileForTest(context, URL_TEXT, runtime)!!

        assertTrue(published.isFile)
        assertFalse("the replaced content file must not survive", File(directory, superseded).exists())
        assertTrue("a fresh cover below the budget must stay untouched", unrelated.isFile)
        assertEquals(unrelatedBytes.toList(), unrelated.readBytes().toList())
        assertEquals(1_000L, unrelated.lastModified())
    }

    @Test
    fun downloadAndLegacyMigrationUseTheSameRawContentDigest() = runBlocking {
        val context = cacheContext()
        // Larger than the streaming buffer so a filename cannot accidentally describe just one chunk.
        val bytes = ByteArray(20_000) { (it % 251).toByte() }
        val urlKey = sha1(URL_TEXT)
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val runtime = runtime(openConnection = { url -> FakeConnection(url, 200, bytes = bytes) })
        ProviderCovers.clearForTest(context, runtime)
        val downloaded = ProviderCovers.fileForTest(context, URL_TEXT, runtime)!!
        assertEquals("$urlKey-$digest", downloaded.name)

        ProviderCovers.clearForTest(context, runtime)
        val directory = cacheDirectory(context).apply { mkdirs() }
        val legacy = File(directory, urlKey).apply { writeBytes(bytes) }
        val replacement = bytes.copyOf().apply { this[lastIndex] = 0xff.toByte() }
        val replacementRuntime = runtime(openConnection = { url -> FakeConnection(url, 200, bytes = replacement) })
        val migrated = ProviderCovers.fileForTest(
            context, URL_TEXT, runtime(openConnection = { error("legacy file must not download") })
        )!!

        assertEquals(downloaded.name, migrated.name)
        assertFalse(legacy.exists())
        assertTrue(migrated.delete())
        val replaced = ProviderCovers.fileForTest(context, URL_TEXT, replacementRuntime)!!
        assertEquals(ProviderCovers.contentFileName(urlKey, replacement), replaced.name)
        assertTrue(replaced.name != migrated.name)
        assertEquals(replaced.absolutePath, ProviderCovers.cachedPath(URL_TEXT))
    }

    private fun sha1(value: String): String =
        MessageDigest.getInstance("SHA-1").digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    private suspend fun assertFailedRenameCleansAttemptPart(renamePartial: (File, File) -> Boolean) {
        val context = cacheContext()
        var partial: File? = null
        val runtime = runtime(
            renamePartial = renamePartial,
            onPartialCreated = { partial = it },
            openConnection = { url -> FakeConnection(url, 200) },
        )
        ProviderCovers.clearForTest(context, runtime)

        assertNull(ProviderCovers.fileForTest(context, URL_TEXT, runtime))

        assertTrue("the attempt must have reached rename", partial != null)
        assertFalse("failed rename/exception must clean only its temp path", checkNotNull(partial).exists())
        assertTrue(cacheDirectory(context).listFiles().orEmpty().none { it.name.endsWith(".part") })
        assertTrue("failed publication must not leave a target", cacheDirectory(context).listFiles().orEmpty().isEmpty())
    }

    private fun runtime(
        ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO,
        downloadSlots: Semaphore = Semaphore(4),
        openConnection: (URL) -> HttpURLConnection = { url -> FakeConnection(url, 200) },
        renamePartial: (File, File) -> Boolean = { partial, target -> partial.renameTo(target) },
        onBeforeCacheHitRemember: (() -> Unit)? = null,
        onAfterRenameBeforeRemember: (() -> Unit)? = null,
        onBeforeTrim: (() -> Unit)? = null,
        onPartialCreated: ((File) -> Unit)? = null,
        onBeforeClear: (() -> Unit)? = null,
    ) = ProviderCoverRuntime(
        ioDispatcher = ioDispatcher,
        downloadSlots = downloadSlots,
        openConnection = openConnection,
        renamePartial = renamePartial,
        onBeforeCacheHitRemember = onBeforeCacheHitRemember,
        onAfterRenameBeforeRemember = onAfterRenameBeforeRemember,
        onBeforeTrim = onBeforeTrim,
        onPartialCreated = onPartialCreated,
        onBeforeClear = onBeforeClear,
    )

    private fun cacheContext(): Context {
        val directory = temporaryFolder.newFolder()
        val application = ApplicationProvider.getApplicationContext<Context>()
        return object : ContextWrapper(application) {
            override fun getCacheDir(): File = directory
            override fun getApplicationContext(): Context = this
        }
    }

    private fun cacheDirectory(context: Context) = File(context.cacheDir, "provider-covers")

    private fun await(latch: CountDownLatch) =
        assertTrue("test seam was not reached", latch.await(TEST_TIMEOUT_SECONDS, TimeUnit.SECONDS))

    private suspend fun completesWithin(job: kotlinx.coroutines.Deferred<Unit>): Boolean =
        withTimeoutOrNull(CLEAR_LOCK_ASSERT_TIMEOUT_MS) { job.await(); true } ?: false

    private class FakeConnection(
        url: URL,
        private val status: Int,
        private val beforeResponse: (() -> Unit)? = null,
        private val bytes: ByteArray = byteArrayOf(1, 2, 3),
    ) : HttpURLConnection(url) {
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
        override fun getResponseCode(): Int {
            beforeResponse?.invoke()
            return status
        }

        override fun getInputStream(): InputStream {
            if (status !in 200..299) throw IOException("HTTP $status")
            return ByteArrayInputStream(bytes)
        }
    }

    private companion object {
        const val URL_TEXT = "https://covers.example.test/album/200x200"
        const val OTHER_URL = "https://covers.example.test/album/other/200x200"
        const val TEST_TIMEOUT_SECONDS = 3L
        const val CLEAR_LOCK_ASSERT_TIMEOUT_MS = 500L
    }
}
