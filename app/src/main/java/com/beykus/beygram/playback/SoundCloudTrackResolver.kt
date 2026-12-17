package com.beykus.beygram.playback

import android.content.Context
import com.beykus.beygram.data.music.provider.MusicProvider
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.MusicProviders
import com.beykus.beygram.data.music.provider.ProviderAudio
import com.beykus.beygram.data.music.provider.ProviderResult
import com.beykus.beygram.data.music.provider.SOUNDCLOUD_TRACK_KEY_PREFIX
import java.io.File
import java.io.IOException
import java.net.URL
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * SoundCloud tracks in the shared queue. A row holds only `sc:<trackId>`; the file is downloaded into a private cache
 * when the row becomes current or next. The stream link is requested at that moment, because a signed SoundCloud URL
 * expires, and requested again once when the server refuses it.
 *
 * SoundCloud serves full tracks as HLS (fMP4): the resolver downloads the manifest, the init segment and every media
 * segment and writes them into one fragmented MP4 file that the player reads like any other local track.
 *
 * Tracks of this source are restricted: they may not be forwarded, shared, exported or put on a profile.
 */
internal object SoundCloudTrackResolver : LazyTrackResolver<String>(SOUNDCLOUD_TRACK_KEY_PREFIX, maxConcurrentFetches = 2) {
    const val PREFIX = SOUNDCLOUD_TRACK_KEY_PREFIX
    const val DIR_NAME = "music-soundcloud"

    override val restricted: Boolean = true

    private const val INDEX_SEPARATOR = ':'

    fun keyOf(trackId: String): String = "$PREFIX$trackId"

    /** The provider track id inside a row key, or null when the key is not a SoundCloud key. */
    fun trackIdOf(key: String): String? {
        if (!key.startsWith(PREFIX)) return null
        return key.removePrefix(PREFIX).substringBefore(INDEX_SEPARATOR).takeIf { it.isNotBlank() }
    }

    /** Downloads in progress, by row key, so the player can show a fetch that has no file yet. */
    private val downloads = ConcurrentHashMap<String, Boolean>()

    private val wiringLock = Any()

    @Volatile
    private var wiredTo: MusicProvider? = null

    fun ensureConfigured(context: Context) {
        val app = context.applicationContext
        val provider = MusicProviders.soundCloud(app) ?: return
        synchronized(wiringLock) {
            if (wiredTo === provider) return
            wiredTo = provider
        }
        setFetch { key ->
            val trackId = trackIdOf(key) ?: return@setFetch Result.success(null)
            Result.success(fetchCopy(key, File(app.cacheDir, DIR_NAME), trackId) { id -> provider.audio(id) })
        }
    }

    /**
     * A temporary failure throws, so the row is tried again after the cooldown. A verdict (track missing, service
     * changed, no full stream) returns null, and the row fails like an unreadable file.
     */
    private suspend fun audioLink(trackId: String, audioOf: suspend (String) -> ProviderResult<ProviderAudio>): ProviderAudio? {
        val result = audioOf(trackId)
        return when (result) {
            is ProviderResult.Success -> result.value
            is ProviderResult.Failure -> when (result.failure) {
                MusicProviderFailure.RateLimited,
                MusicProviderFailure.Unavailable,
                MusicProviderFailure.Network,
                MusicProviderFailure.Unknown -> throw IOException("SoundCloud audio is not available right now")
                MusicProviderFailure.NotFound,
                MusicProviderFailure.ServiceChanged,
                MusicProviderFailure.NotSignedIn,
                MusicProviderFailure.SubscriptionRequired,
                MusicProviderFailure.SessionExpired -> null
            }
        }
    }

    private suspend fun fetchCopy(
        key: String,
        dir: File,
        trackId: String,
        audioOf: suspend (String) -> ProviderResult<ProviderAudio>,
    ): String? {
        downloads[key] = true
        try {
            dir.mkdirs()
            var link = audioLink(trackId, audioOf) ?: return null
            var retried = false
            while (true) {
                try {
                    return download(link, dir).absolutePath
                } catch (expired: LinkExpired) {
                    // The signed link lived less than the download took: one fresh link, then give up for this attempt.
                    if (retried) return null
                    retried = true
                    link = audioLink(trackId, audioOf) ?: return null
                }
            }
        } finally {
            downloads.remove(key)
        }
    }

    /** True while a fetch for [key] is running; used to show progress in the queue row. */
    fun isDownloading(key: String): Boolean = downloads.containsKey(key)

    private fun download(link: ProviderAudio, dir: File): File {
        dir.mkdirs()
        val isHls = link.url.substringBefore('?').endsWith(".m3u8", ignoreCase = true)
        val target = File(dir, "${UUID.randomUUID()}.${if (isHls) "mp4" else extensionFor(link.codec)}")
        try {
            if (isHls) downloadHls(link.url, target) else downloadProgressive(link.url, target)
            if (target.length() == 0L) throw IOException("SoundCloud download was empty")
            return target
        } catch (error: Throwable) {
            target.delete()
            throw error
        }
    }

    private class LinkExpired : IOException("The SoundCloud link was refused")

    private fun downloadProgressive(url: String, target: File) {
        val response = execute(url)
        response.use { res ->
            if (res.code == 403 || res.code == 410) throw LinkExpired()
            if (res.code !in 200..299) throw IOException("SoundCloud download answered ${res.code}")
            val body = res.body ?: throw IOException("SoundCloud download had no body")
            body.byteStream().use { input ->
                target.outputStream().use { output -> input.copyTo(output, 16 * 1024) }
            }
        }
    }

    private fun downloadHls(manifestUrl: String, target: File) {
        val manifest = execute(manifestUrl).use { res ->
            if (res.code == 403 || res.code == 410) throw LinkExpired()
            if (res.code !in 200..299) throw IOException("SoundCloud manifest answered ${res.code}")
            res.body?.string().orEmpty()
        }
        val base = URL(manifestUrl)
        val segments = ArrayList<String>()
        var init: String? = null
        manifest.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty()) return@forEach
            if (line.startsWith("#EXT-X-MAP:")) {
                URI_ATTR.find(line)?.groupValues?.getOrNull(1)?.let { init = resolveUrl(base, it) }
            } else if (!line.startsWith("#")) {
                segments += resolveUrl(base, line)
            }
        }
        if (segments.isEmpty()) throw IOException("SoundCloud manifest had no segments")
        target.outputStream().use { output ->
            init?.let { url -> copySegment(url, output) }
            segments.forEach { url -> copySegment(url, output) }
        }
    }

    private fun copySegment(url: String, output: java.io.OutputStream) {
        execute(url).use { res ->
            if (res.code == 403 || res.code == 410) throw LinkExpired()
            if (res.code !in 200..299) throw IOException("SoundCloud segment answered ${res.code}")
            val body = res.body ?: throw IOException("SoundCloud segment had no body")
            body.byteStream().use { input -> input.copyTo(output, 32 * 1024) }
        }
    }

    private fun execute(url: String) = try {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", SOUNDCLOUD_STREAM_UA)
            .header("Referer", "https://soundcloud.com/")
            .build()
        httpClient.newCall(request).execute()
    } catch (error: IOException) {
        throw error
    } catch (error: RuntimeException) {
        throw IOException("SoundCloud request failed", error)
    }

    private fun resolveUrl(base: URL, value: String): String = try {
        URL(base, value).toString()
    } catch (_: IOException) {
        value
    }

    private fun extensionFor(codec: String): String = when (codec.lowercase()) {
        "mp3" -> "mp3"
        "aac", "he-aac", "heaac" -> "m4a"
        "flac" -> "flac"
        else -> "audio"
    }

    override fun pathOf(track: String): String = track

    override fun discardCopy(path: String) {
        File(path).delete()
    }

    override fun handOverCopy(path: String) {
        val dir = File(path).parentFile ?: return
        if (dir.name != DIR_NAME) return
        pruneCopies(dir)
    }

    /** Removes unreferenced audio files from the SoundCloud cache directory. */
    fun pruneUnused(context: Context) {
        val dir = File(context.applicationContext.cacheDir, DIR_NAME)
        if (dir.isDirectory) pruneCopies(dir)
    }

    internal fun pruneCopies(dir: File, keepPaths: Set<String> = livePaths() + PlaybackEngine.musicPathsInUse()) {
        dir.listFiles().orEmpty().forEach { file ->
            if (file.absolutePath !in keepPaths) file.delete()
        }
    }

    private val URI_ATTR = Regex("URI=\"([^\"]+)\"")

    private const val SOUNDCLOUD_STREAM_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
}
