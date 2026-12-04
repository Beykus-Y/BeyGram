package com.beykus.beygram.data.music.provider

import android.content.Context
import com.beykus.beygram.data.vpn.MihomoProxyClient
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Disk cache of the cover pictures of an optional music source. A cover is downloaded once by its address into the
 * app cache and then shown from the file, so the existing artwork view and the player read it like any other cover.
 *
 * Requests go out directly, never through the local proxy, like the other requests of the source. The cache is
 * bounded: the oldest files are deleted once it grows past [MAX_BYTES]. It is cleared on sign-out.
 */
object ProviderCovers {
    private const val DIRECTORY = "provider-covers"
    private const val MAX_BYTES = 48L * 1024 * 1024
    private const val MAX_FILE_BYTES = 4L * 1024 * 1024
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000

    /** Rows scrolling into view ask together; a few downloads at a time keep the list and the service calm. */
    private val downloads = Semaphore(4)

    /** One lock per active address, so two rows with the same cover download it once. */
    private class UrlLock(val mutex: Mutex, var users: Int = 0)
    private val locks = HashMap<String, UrlLock>()

    /** When each failed address last failed. It is not asked again for [RETRY_AFTER_MS], so a scroll does not retry it. */
    private val failed = HashMap<String, Long>()
    private const val RETRY_AFTER_MS = 5L * 60 * 1000

    /**
     * Covers this process already downloaded, by address. A surface asks [cachedPath] before it renders, so a cover that
     * is on disk is shown on the first frame instead of after a disk check.
     */
    private val resolved = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > 256
    }

    /**
     * Bumped by [clear]. A download that started before a clear does not publish its file: the cover of a signed-out
     * account never comes back after the cache was emptied. Publishing and clearing hold [publishLock].
     */
    @Volatile
    private var generation = 0
    private val publishLock = Any()
    /** Serializes file lookup/touch/trim so a concurrent trim cannot race a cache-hit LRU update. */
    private val cacheFilesLock = Any()

    private fun root(context: Context): File = File(context.applicationContext.cacheDir, DIRECTORY)

    /**
     * The address of the same cover at [sizePx] pixels. Covers of the source carry their size as the last path part,
     * such as `…/200x200`; other addresses are returned unchanged.
     */
    fun sized(url: String, sizePx: Int): String = url.replace(SIZE_SUFFIX, "/${sizePx}x$sizePx")

    /** The cached file of [url], downloading it when needed. Null when it cannot be downloaded. Call it off the main thread. */
    suspend fun file(context: Context, url: String): File? = withContext(Dispatchers.IO) {
        if (!url.startsWith("https://")) return@withContext null
        val urlKey = hash(url)
        cachedFile(context, url, urlKey)?.let { return@withContext it }
        val failedAt = synchronized(failed) { failed[url] }
        if (failedAt != null && System.currentTimeMillis() - failedAt < RETRY_AFTER_MS) return@withContext null
        val lock = synchronized(locks) { (locks[url] ?: UrlLock(Mutex()).also { locks[url] = it }).also { it.users++ } }
        try {
            lock.mutex.withLock {
                cachedFile(context, url, urlKey)?.let { return@withLock it }
                downloads.withPermit { download(context, url, urlKey) }
            }
        } finally {
            synchronized(locks) {
                lock.users--
                if (lock.users == 0 && locks[url] === lock) locks.remove(url)
            }
        }
    }

    /**
     * A cover's file name contains a digest of its bytes. Its mtime remains free to track LRU access without changing
     * the decoded-artwork identity. The file is immutable after publication; replacing the bytes publishes a new name.
     */
    internal fun artworkCacheIdentity(file: File): String? =
        file.name.takeIf { file.parentFile?.name == DIRECTORY && CONTENT_FILE_NAME.matches(it) }

    internal fun contentFileName(urlKey: String, bytes: ByteArray): String =
        "$urlKey-${sha256(bytes)}"

    private fun cachedFile(context: Context, url: String, urlKey: String): File? = synchronized(cacheFilesLock) {
        val directory = root(context)
        val remembered = synchronized(resolved) { resolved[url] }?.let(::File)
        val hit = remembered?.takeIf { isUsableCover(it, urlKey) }
            ?: findOnDisk(directory, urlKey)
            ?: migrateLegacyFile(directory, urlKey)
        hit?.also {
            it.setLastModified(System.currentTimeMillis())
            rememberResolved(url, it)
        }
    }

    private fun isUsableCover(file: File, urlKey: String): Boolean =
        file.isFile && file.length() > 0 && file.name.startsWith("$urlKey-") && CONTENT_FILE_NAME.matches(file.name)

    private fun findOnDisk(directory: File, urlKey: String): File? =
        directory.listFiles()
            ?.asSequence()
            ?.filter { isUsableCover(it, urlKey) }
            ?.maxByOrNull { it.lastModified() }

    /** One-time migration of the previous URL-only filename to an immutable content-addressed name. */
    private fun migrateLegacyFile(directory: File, urlKey: String): File? {
        val legacy = File(directory, urlKey)
        if (!legacy.isFile || legacy.length() <= 0) return null
        val target = File(directory, "$urlKey-${sha256(legacy)}")
        if (target.exists()) {
            legacy.delete()
            return target.takeIf { it.isFile && it.length() > 0 }
        }
        return target.takeIf { legacy.renameTo(it) }
    }

    /** The file of [url] if this process already resolved it. Cheap and main-thread safe: no disk access. */
    fun cachedPath(url: String): String? = synchronized(resolved) { resolved[url] }

    private fun rememberResolved(url: String, file: File) {
        synchronized(resolved) { resolved[url] = file.absolutePath }
    }

    /** Deletes every cached cover, for example after sign-out. */
    suspend fun clear(context: Context) = withContext(Dispatchers.IO) {
        synchronized(cacheFilesLock) {
            synchronized(failed) { failed.clear() }
            synchronized(resolved) { resolved.clear() }
            synchronized(publishLock) {
                generation++
                root(context).listFiles()?.forEach { it.delete() }
            }
        }
    }

    private fun download(context: Context, url: String, urlKey: String): File? {
        val dir = root(context)
        dir.mkdirs()
        val startedIn = generation
        val partial = File(dir, "$urlKey.part")
        var connection: HttpURLConnection? = null
        return try {
            connection = MihomoProxyClient.openConnection(URL(url), proxy = null)
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.instanceFollowRedirects = true
            if (connection.responseCode !in 200..299) throw IOException("HTTP ${connection.responseCode}")
            var written = 0L
            val digest = MessageDigest.getInstance("SHA-256")
            connection.inputStream.use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        written += read
                        if (written > MAX_FILE_BYTES) throw IOException("cover too large")
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                    }
                }
            }
            if (written == 0L) throw IOException("empty cover")
            val target = File(dir, "$urlKey-${digest.digest().toHex()}")
            val result = synchronized(cacheFilesLock) {
                val published = synchronized(publishLock) {
                    if (startedIn != generation) false
                    else if (target.exists()) {
                        partial.delete()
                        target.setLastModified(System.currentTimeMillis())
                        true
                    } else partial.renameTo(target)
                }
                if (published && target.isFile) {
                    trim(dir)
                    rememberResolved(url, target)
                    target
                } else null
            }
            if (result == null) {
                partial.delete()
                return null
            }
            result
        } catch (e: CancellationException) {
            partial.delete()
            throw e
        } catch (e: Exception) {
            partial.delete()
            synchronized(failed) { failed[url] = System.currentTimeMillis() }
            null
        } finally {
            connection?.disconnect()
        }
    }

    /** Deletes the least recently used covers until the cache fits [MAX_BYTES]. */
    internal fun trim(dir: File, maxBytes: Long = MAX_BYTES) {
        synchronized(cacheFilesLock) {
            val files = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") } ?: return
            var total = files.sumOf { it.length() }
            if (total <= maxBytes) return
            for (file in files.sortedBy { it.lastModified() }) {
                if (total <= maxBytes) break
                val size = file.length()
                if (file.delete()) total -= size
            }
        }
    }

    private fun hash(url: String): String =
        MessageDigest.getInstance("SHA-1").digest(url.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHex()
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private val SIZE_SUFFIX = Regex("/\\d+x\\d+$")
    private val CONTENT_FILE_NAME = Regex("[0-9a-f]{40}-[0-9a-f]{64}")
}
