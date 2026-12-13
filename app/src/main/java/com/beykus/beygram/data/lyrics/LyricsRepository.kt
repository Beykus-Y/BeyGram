package com.beykus.beygram.data.lyrics

import android.content.Context
import com.beykus.beygram.data.music.provider.MusicProviders
import com.beykus.beygram.domain.lyrics.LyricsDocument
import com.beykus.beygram.domain.lyrics.LyricsFetchResult
import com.beykus.beygram.domain.lyrics.LyricsLoadState
import com.beykus.beygram.domain.lyrics.LyricsSource
import com.beykus.beygram.domain.lyrics.LyricsSourceId
import com.beykus.beygram.domain.lyrics.LyricsSyncMode
import com.beykus.beygram.domain.lyrics.LyricsUnavailableReasonV2
import com.beykus.beygram.domain.music.TrackAudioSource
import com.beykus.beygram.domain.music.TrackIdentity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.security.MessageDigest

/**
 * Coordinates multi-source lyrics lookup with bounded concurrency, early usable result emission,
 * ranking, cancellation, stale-callback protection, and bounded memory/disk caching with TTL.
 */
class LyricsRepository(
    private val sources: List<LyricsSource>,
    private val diskCache: LyricsDiskCache? = null,
    private val now: () -> Long = { System.currentTimeMillis() },
    private val maxConcurrency: Int = 2,
    private val alternateTimeoutMs: Long = 12_000L,
    private val totalTimeoutMs: Long = 35_000L,
) {
    private sealed interface MemoryEntry {
        val storedAtMs: Long
        val ttlMs: Long

        data class Hit(
            val document: LyricsDocument,
            val score: Float,
            override val storedAtMs: Long,
            override val ttlMs: Long,
        ) : MemoryEntry

        data class Miss(
            override val storedAtMs: Long,
            override val ttlMs: Long,
            val reason: LyricsUnavailableReasonV2,
        ) : MemoryEntry
    }

    private val cacheLock = Any()

    private data class OriginalLookup(
        val identity: TrackIdentity,
        val storageKey: String,
        val source: LyricsSource,
        val epoch: CacheEpoch,
    )

    private class OriginalFlight(val result: Deferred<LyricsFetchResult>, var subscribers: Int = 1)
    private val originalInFlight = mutableMapOf<OriginalLookup, OriginalFlight>()
    // Provider Retry-After is a temporary cooldown, never a cached NoText result.
    private val cooldowns = object : LinkedHashMap<String, Long>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > MEMORY_CACHE_LIMIT
    }

    private class CacheEpoch(var observers: Int = 1) {
        @Volatile
        var current = true
    }

    // Only tracks with living observers retain an epoch. A detached epoch can never rejoin.
    private val activeEpochs = mutableMapOf<String, CacheEpoch>()

    private fun acquireCacheEpoch(key: String, job: Job): CacheEpoch {
        val epoch = synchronized(cacheLock) {
            activeEpochs[key]?.also { it.observers++ } ?: CacheEpoch().also { activeEpochs[key] = it }
        }
        job.invokeOnCompletion {
            synchronized(cacheLock) {
                if (--epoch.observers == 0 && activeEpochs[key] === epoch) activeEpochs.remove(key)
            }
        }
        return epoch
    }

    private val memoryCache = object : LinkedHashMap<String, MemoryEntry>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MemoryEntry>?): Boolean =
            size > MEMORY_CACHE_LIMIT
    }

    fun observeLyrics(
        identity: TrackIdentity,
        settings: LyricsSourceSettings,
        forceRefresh: Boolean = false,
    ): Flow<LyricsLoadState> = channelFlow {
        send(LyricsLoadState.Loading)
        val key = cacheKey(identity)
        val negKey = negativeCacheKey(identity, settings)
        if (forceRefresh) {
            invalidateOffMain(identity)
        }

        val epoch = acquireCacheEpoch(key, checkNotNull(currentCoroutineContext()[Job]))
        val startedDiskGen = diskCache?.currentGeneration() ?: 0

        val currentMs = now()
        val cachedHit = readMemoryHit(key, currentMs)
            ?.takeIf { isAllowedBySettingsAndPrivacy(it.document, identity, settings) }
        if (cachedHit != null) {
            send(LyricsLoadState.Ready(cachedHit.document, isUpgrading = false))
            return@channelFlow
        }
        val diskHit = if (diskCache != null) {
            withContext(Dispatchers.IO) { diskCache.get(key, currentMs) }
        } else null
        val usableDiskHit = diskHit?.takeIf { isAllowedBySettingsAndPrivacy(it.document, identity, settings) }
        if (usableDiskHit != null) {
            writeMemory(key, MemoryEntry.Hit(usableDiskHit.document, 1f, usableDiskHit.storedAtMs, usableDiskHit.ttlMs), epoch)
            send(LyricsLoadState.Ready(usableDiskHit.document, isUpgrading = false))
            return@channelFlow
        }

        if (!forceRefresh) {
            val coolingDown = synchronized(cacheLock) {
                val until = cooldowns[negKey] ?: 0L
                if (currentMs >= until) { cooldowns.remove(negKey); false } else true
            }
            if (coolingDown) {
                send(LyricsLoadState.Unavailable(LyricsUnavailableReasonV2.Failed))
                return@channelFlow
            }
            readNegativeCacheReason(negKey, currentMs)?.let { cachedReason ->
                send(LyricsLoadState.Unavailable(cachedReason))
                return@channelFlow
            }
        }

        val eligibleSources = sources.filter { source ->
            isSourceEnabled(source.id, settings) &&
                (!source.isExternalNetwork || (settings.externalLookupEnabled && identity.allowsExternalLyrics)) &&
                source.supports(identity)
        }

        if (eligibleSources.isEmpty() && sources.none { source ->
                source is AlternateLyricsSource && isSourceEnabled(source.id, settings) &&
                    (!source.isExternalNetwork || (settings.externalLookupEnabled && identity.allowsExternalLyrics))
            }) {
            send(LyricsLoadState.Unavailable(fallbackUnavailableReason(identity, settings, sawAuth = false, sawRetryable = false)))
            return@channelFlow
        }

        val semaphore = Semaphore(maxConcurrency.coerceAtLeast(1))
        val stateLock = Any()
        var best: RankedDoc? = null
        var sawAuth = false
        var sawRetryable = false
        var retryAfterMs: Long? = null
        var sawNonRetryableFailure = false
        var alternateSourceFailed = false
        var remaining = eligibleSources.size

        val lookupStartedNs = System.nanoTime()
        val originalCompleted = withTimeoutOrNull(totalTimeoutMs) {
          coroutineScope {
            eligibleSources.map { source ->
                async {
                    val outcome = semaphore.withPermit {
                        if (!forceRefresh && source.id == LyricsSourceId.LrcLib && source.isExternalNetwork) {
                            fetchSharedOriginal(OriginalLookup(identity, key, source, epoch))
                        } else {
                            source.fetch(identity)
                        }
                    }
                    val emitDoc: LyricsDocument?
                    val emitUpgrading: Boolean
                    synchronized(stateLock) {
                        remaining -= 1
                        when (outcome) {
                            is LyricsFetchResult.Found -> {
                                val candidate = RankedDoc(outcome.document, outcome.matchScore)
                                if (isUsable(outcome.document) && (best == null || isBetter(candidate, best!!))) {
                                    best = candidate
                                    emitDoc = candidate.document
                                    emitUpgrading = remaining > 0
                                } else {
                                    emitDoc = null
                                    emitUpgrading = false
                                }
                            }
                            LyricsFetchResult.AuthRequired -> {
                                if (source is AlternateLyricsSource) alternateSourceFailed = true
                                sawAuth = true
                                emitDoc = null
                                emitUpgrading = false
                            }
                            is LyricsFetchResult.Unavailable -> {
                                if (source is AlternateLyricsSource) alternateSourceFailed = true
                                if (outcome.retryable) {
                                    sawRetryable = true
                                    outcome.retryAfterMs?.let { retryAfterMs = maxOf(retryAfterMs ?: 0, it) }
                                } else {
                                    sawNonRetryableFailure = true
                                }
                                emitDoc = null
                                emitUpgrading = false
                            }
                            LyricsFetchResult.NotFound -> {
                                emitDoc = null
                                emitUpgrading = false
                            }
                        }
                    }
                    if (emitDoc != null && emitUpgrading) {
                        send(LyricsLoadState.Ready(emitDoc, isUpgrading = true))
                    }
                }
            }.awaitAll()
          }
          true
        } ?: false
        if (!originalCompleted) sawRetryable = true

        // Preserve the original concurrent search and upgrades. Only search variants after every
        // original source returned a definitive miss; failures and cancellation are not misses.
        if (best == null && originalCompleted && !alternateSourceFailed) {
            val alternateSources = sources.filter { source ->
                source is AlternateLyricsSource && isSourceEnabled(source.id, settings) &&
                    (!source.isExternalNetwork || (settings.externalLookupEnabled && identity.allowsExternalLyrics))
            }
            var exhausted = true
            var attempts = 0
            val elapsedMs = (System.nanoTime() - lookupStartedNs) / 1_000_000L
            val remainingMs = (totalTimeoutMs - elapsedMs).coerceAtLeast(0L)
            val completed = withTimeoutOrNull(minOf(alternateTimeoutMs, remainingMs)) {
                search@ for (candidate in LyricsQueryCandidates.generate(identity)) {
                    for (source in alternateSources) {
                        if (!source.supports(candidate)) continue
                        if (attempts >= ALTERNATE_REQUEST_LIMIT) {
                            exhausted = false
                            break@search
                        }
                        attempts++
                        when (val outcome = (source as AlternateLyricsSource).fetchAlternative(candidate)) {
                            is LyricsFetchResult.Found -> {
                                if (!isUsable(outcome.document)) continue
                                // A simplified version label cannot establish that timings match
                                // the playing recording. Keep the words but discard those timings.
                                val originalMetadata = listOf(identity.title, identity.artist, identity.localFilePath?.let { File(it).name }.orEmpty()).joinToString(" ")
                                val strippedVersion = VERSION_LABEL.containsMatchIn(originalMetadata) &&
                                    !VERSION_LABEL.containsMatchIn(candidate.title + " " + candidate.artist)
                                val document = if (strippedVersion) outcome.document.copy(
                                    syncMode = LyricsSyncMode.Plain,
                                    lines = outcome.document.lines.map { it.copy(startMs = null, endMs = null, words = emptyList()) },
                                ) else outcome.document
                                best = RankedDoc(document, outcome.matchScore)
                                break@search
                            }
                            LyricsFetchResult.NotFound -> Unit
                            LyricsFetchResult.AuthRequired -> { sawAuth = true; break@search }
                            is LyricsFetchResult.Unavailable -> {
                                if (outcome.retryable) {
                                    sawRetryable = true
                                    retryAfterMs = outcome.retryAfterMs
                                } else sawNonRetryableFailure = true
                                break@search
                            }
                        }
                    }
                }
                true
            } ?: false
            if (!completed || !exhausted) sawRetryable = true
        }

        val finalBest = best
        if (finalBest != null) {
            val storedAt = now()
            val ttl = positiveTtl(finalBest.document.attribution.sourceId)
            writeMemory(key, MemoryEntry.Hit(finalBest.document, finalBest.score, storedAt, ttl), epoch)
            if (diskCache != null) {
                withContext(Dispatchers.IO) {
                    diskCache.put(key, finalBest.document, ttl, storedAt, expectedGeneration = startedDiskGen) { epoch.current }
                }
            }
            send(LyricsLoadState.Ready(finalBest.document, isUpgrading = false))
        } else {
            val reason = fallbackUnavailableReason(identity, settings, sawAuth, sawRetryable || sawNonRetryableFailure)
            if (sawRetryable && retryAfterMs != null) synchronized(cacheLock) {
                if (epoch.current) cooldowns[negKey] = now() + retryAfterMs!!.coerceIn(RETRYABLE_BACKOFF_MIN_MS, RETRYABLE_BACKOFF_MAX_MS)
            }
            if (!sawAuth && !sawNonRetryableFailure && !sawRetryable) {
                val negTtl = if (identity.audioSource == TrackAudioSource.YandexMusic) YANDEX_NEGATIVE_TTL_MS else EXTERNAL_NEGATIVE_TTL_MS
                writeMemory(negKey, MemoryEntry.Miss(now(), negTtl, reason), epoch)
            }
            send(LyricsLoadState.Unavailable(reason))
        }
    }

    /** Share only the original external LRCLIB call, not each observer's ranking/upgrade or deadline. */
    private suspend fun fetchSharedOriginal(key: OriginalLookup): LyricsFetchResult {
        val context = currentCoroutineContext()
        val flight = synchronized(cacheLock) {
            if (!key.epoch.current) return@synchronized null
            originalInFlight[key]?.takeUnless { it.result.isCompleted }?.also { it.subscribers++ }
                ?: OriginalFlight(CoroutineScope(context.minusKey(Job)).async(start = CoroutineStart.LAZY) {
                    key.source.fetch(key.identity)
                }).also { originalInFlight[key] = it }
        }
        if (flight == null) return key.source.fetch(key.identity)
        try {
            return flight.result.await()
        } finally {
            val cancel = synchronized(cacheLock) {
                if (--flight.subscribers == 0) {
                    if (originalInFlight[key] === flight) originalInFlight.remove(key)
                    !flight.result.isCompleted
                } else false
            }
            if (cancel) flight.result.cancel()
        }
    }

    suspend fun invalidateOffMain(identity: TrackIdentity) {
        invalidateMemory(identity)
        if (diskCache != null) {
            val key = cacheKey(identity)
            withContext(Dispatchers.IO) { diskCache.remove(key) }
        }
    }

    suspend fun clearCacheOffMain() {
        clearMemoryCache()
        if (diskCache != null) {
            withContext(Dispatchers.IO) { diskCache.clear() }
        }
    }

    /** Clears both in-memory and disk-cached lyrics belonging to [accountId] on sign-out or account removal. */
    suspend fun clearAccountCacheOffMain(accountId: String) {
        if (accountId.isBlank()) return
        val prefix = "$accountId|"
        synchronized(cacheLock) {
            activeEpochs.entries.removeAll { (key, epoch) ->
                if (!key.startsWith(prefix)) return@removeAll false
                epoch.current = false
                true
            }
            originalInFlight.keys.removeAll { it.storageKey.startsWith(prefix) }
            cooldowns.keys.removeAll { it.startsWith(prefix) }
            val iter = memoryCache.keys.iterator()
            while (iter.hasNext()) {
                if (iter.next().startsWith(prefix)) iter.remove()
            }
        }
        if (diskCache != null) {
            withContext(Dispatchers.IO) { diskCache.removeByAccount(accountId) }
        }
    }

    fun invalidate(identity: TrackIdentity) {
        invalidateMemory(identity)
        diskCache?.remove(cacheKey(identity))
    }

    fun clearCache() {
        clearMemoryCache()
        diskCache?.clear()
    }

    private fun invalidateMemory(identity: TrackIdentity) {
        val key = cacheKey(identity)
        val negPrefix = "$key|neg|"
        synchronized(cacheLock) {
            memoryCache.remove(key)
            activeEpochs.remove(key)?.current = false
            originalInFlight.keys.removeAll { it.storageKey == key }
            cooldowns.keys.removeAll { it.startsWith(negPrefix) }
            val iter = memoryCache.keys.iterator()
            while (iter.hasNext()) {
                if (iter.next().startsWith(negPrefix)) iter.remove()
            }
        }
    }

    private fun clearMemoryCache() {
        synchronized(cacheLock) {
            activeEpochs.values.forEach { it.current = false }
            activeEpochs.clear()
            originalInFlight.clear()
            memoryCache.clear()
            cooldowns.clear()
        }
    }

    private fun readMemoryHit(key: String, atMs: Long): MemoryEntry.Hit? = synchronized(cacheLock) {
        val entry = memoryCache[key] ?: return null
        if (atMs - entry.storedAtMs >= entry.ttlMs) {
            memoryCache.remove(key)
            return null
        }
        entry as? MemoryEntry.Hit
    }

    private fun readNegativeCacheReason(negKey: String, atMs: Long): LyricsUnavailableReasonV2? = synchronized(cacheLock) {
        val entry = memoryCache[negKey] ?: return null
        if (atMs - entry.storedAtMs >= entry.ttlMs) {
            memoryCache.remove(negKey)
            return null
        }
        (entry as? MemoryEntry.Miss)?.reason
    }

    private fun writeMemory(key: String, entry: MemoryEntry, epoch: CacheEpoch) = synchronized(cacheLock) {
        if (epoch.current) {
            memoryCache[key] = entry
        }
    }

    private fun isSourceEnabled(id: LyricsSourceId, settings: LyricsSourceSettings): Boolean = when (id) {
        LyricsSourceId.YandexMusic -> settings.yandexEnabled
        LyricsSourceId.EmbeddedTags -> settings.embeddedTagsEnabled
        LyricsSourceId.LrcLib -> settings.lrcLibEnabled
        LyricsSourceId.LocalSpeech -> false
    }

    private fun isAllowedBySettingsAndPrivacy(
        doc: LyricsDocument,
        identity: TrackIdentity,
        settings: LyricsSourceSettings,
    ): Boolean {
        if (!isSourceEnabled(doc.attribution.sourceId, settings)) return false
        if (doc.attribution.isExternalLookup) {
            return settings.externalLookupEnabled && identity.allowsExternalLyrics
        }
        return true
    }

    private val TrackIdentity.allowsExternalLyrics: Boolean
        get() = privacy.allowsExternalMetadataLookup

    private fun fallbackUnavailableReason(
        identity: TrackIdentity,
        settings: LyricsSourceSettings,
        sawAuth: Boolean,
        sawRetryable: Boolean,
    ): LyricsUnavailableReasonV2 = when {
        sawAuth -> LyricsUnavailableReasonV2.NotSignedIn
        sawRetryable -> LyricsUnavailableReasonV2.Failed
        !identity.allowsExternalLyrics -> LyricsUnavailableReasonV2.RestrictedPrivacy
        !settings.externalLookupEnabled -> LyricsUnavailableReasonV2.ExternalLookupDisabled
        else -> LyricsUnavailableReasonV2.NoText
    }

    private fun positiveTtl(sourceId: LyricsSourceId): Long = when (sourceId) {
        LyricsSourceId.YandexMusic -> YANDEX_POSITIVE_TTL_MS
        LyricsSourceId.EmbeddedTags,
        LyricsSourceId.LocalSpeech,
        LyricsSourceId.LrcLib -> EXTERNAL_POSITIVE_TTL_MS
    }

    private fun isUsable(document: LyricsDocument): Boolean =
        document.isInstrumentalTrack || document.lines.any { it.text.isNotBlank() } || !document.plainText.isNullOrBlank()

    private fun isBetter(candidate: RankedDoc, current: RankedDoc): Boolean {
        val cRank = candidate.rank
        val curRank = current.rank
        if (cRank != curRank) return cRank > curRank
        return candidate.score > current.score
    }

    private fun cacheKey(identity: TrackIdentity): String {
        // Older keys do not contain metadata and cannot safely be migrated across versions.
        val digest = MessageDigest.getInstance("SHA-256")
        listOf(identity.title, identity.artist, identity.album, identity.localFilePath.orEmpty()).forEach {
            val bytes = it.toByteArray(Charsets.UTF_8)
            digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.size).array())
            digest.update(bytes)
        }
        val metadataHash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return "${identity.accountId}|${trackPart(identity)}|${identity.durationMs}|${identity.isrc.orEmpty()}|meta=$metadataHash|lyrics1515-v${LyricsDocument.CURRENT_FORMAT_VERSION}"
    }

    internal fun legacyCacheKey(identity: TrackIdentity): String =
        "${identity.accountId}|${trackPart(identity)}|${identity.durationMs}|${identity.isrc.orEmpty()}|lyrics3-v${LyricsDocument.CURRENT_FORMAT_VERSION}"

    private fun trackPart(identity: TrackIdentity): String =
        if (identity.providerTrackId != null) {
            "ym:${identity.providerTrackId}"
        } else {
            identity.playbackKey
        }

    private fun negativeCacheKey(identity: TrackIdentity, settings: LyricsSourceSettings): String =
        "${cacheKey(identity)}|neg|ext=${settings.externalLookupEnabled}" +
            "|emb=${settings.embeddedTagsEnabled}|ym=${settings.yandexEnabled}|lrc=${settings.lrcLibEnabled}" +
            "|file=${!identity.localFilePath.isNullOrBlank()}|priv=${identity.allowsExternalLyrics}|pol=2"

    private data class RankedDoc(val document: LyricsDocument, val score: Float) {
        val rank: Int = when (document.syncMode) {
            LyricsSyncMode.WordSynced -> {
                val vocal = document.lines.count { !it.isInstrumental && it.text.isNotBlank() }
                val timed = document.lines.count { line ->
                    !line.isInstrumental && line.words.any { it.endMs > it.startMs }
                }
                if (timed == 0) 2
                else if (document.attribution.isExternalLookup && (score < 0.82f || timed * 2 < vocal)) 1
                else 3
            }
            LyricsSyncMode.LineSynced -> 2
            LyricsSyncMode.Plain -> 0
        }
    }

    companion object {
        private val VERSION_LABEL = Regex("(?i)\\b(?:slowed|speed(?:ed)?\\s*up|sped\\s*up|reverb|nightcore)\\b")
        private const val ALTERNATE_REQUEST_LIMIT = 12
        private const val MEMORY_CACHE_LIMIT = 64
        private const val YANDEX_POSITIVE_TTL_MS = 10 * 60_000L
        private const val EXTERNAL_POSITIVE_TTL_MS = 7L * 24 * 60 * 60_000L
        private const val YANDEX_NEGATIVE_TTL_MS = 60_000L
        private const val EXTERNAL_NEGATIVE_TTL_MS = 15 * 60_000L
        private const val RETRYABLE_BACKOFF_MIN_MS = 15_000L
        private const val RETRYABLE_BACKOFF_MAX_MS = 10 * 60_000L
    }
}

object AppLyricsRepository {
    @Volatile
    private var instance: LyricsRepository? = null

    fun get(context: Context): LyricsRepository {
        instance?.let { return it }
        return synchronized(this) {
            instance?.let { return it }
            val app = context.applicationContext
            val created = LyricsRepository(
                sources = listOf(
                    EmbeddedTagsLyricsSource(),
                    YandexLyricsSource { MusicProviders.yandex(app) },
                    LrcLibLyricsSource(isExternalLookupEnabled = { LyricsSettingsStore.current(app).externalLookupEnabled }),
                ),
                diskCache = LyricsDiskCache(File(app.cacheDir, "lyrics-v1")),
            )
            instance = created
            created
        }
    }
}
