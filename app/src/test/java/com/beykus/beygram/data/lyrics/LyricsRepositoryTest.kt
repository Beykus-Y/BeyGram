package com.beykus.beygram.data.lyrics

import com.beykus.beygram.domain.lyrics.LyricWord
import com.beykus.beygram.domain.lyrics.LyricsAttribution
import com.beykus.beygram.domain.lyrics.LyricsDocument
import com.beykus.beygram.domain.lyrics.LyricsFetchResult
import com.beykus.beygram.domain.lyrics.LyricsLoadState
import com.beykus.beygram.domain.lyrics.LyricsSource
import com.beykus.beygram.domain.lyrics.LyricsSourceId
import com.beykus.beygram.domain.lyrics.LyricsSyncMode
import com.beykus.beygram.domain.lyrics.LyricsUnavailableReasonV2
import com.beykus.beygram.domain.lyrics.RichLyricLine
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.music.TrackAudioSource
import com.beykus.beygram.domain.music.TrackIdentity
import com.beykus.beygram.domain.music.TrackPrivacyFlags
import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.playback.PlaybackOrigin
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.atomic.AtomicInteger

class LyricsRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun publicTelegramTrack(accountId: String = "acc1", protectedChat: Boolean? = false) =
        TrackIdentity.fromPlaybackItem(
            PlaybackItem(
                key = "tg|$accountId|chat:1:message:2|Audio|3",
                kind = MediaKind.Audio,
                path = "",
                title = "M83 — Midnight City",
                trackTitle = "Midnight City",
                performer = "M83",
                durationSeconds = 243,
                origin = PlaybackOrigin(1L, 2L, accountId),
                accountId = accountId,
            ),
            protectedChat = protectedChat,
        )

    private fun doc(id: LyricsSourceId, mode: LyricsSyncMode, text: String, external: Boolean): LyricsDocument {
        val line = RichLyricLine(
            startMs = if (mode == LyricsSyncMode.Plain) null else 1_000L,
            text = text,
            words = if (mode == LyricsSyncMode.WordSynced) {
                listOfNotNull(LyricWord.validated(text, 1_000L, 1_500L, 0, text.length))
            } else emptyList(),
        )
        return LyricsDocument(
            syncMode = mode,
            lines = listOf(line),
            plainText = if (mode == LyricsSyncMode.Plain) text else null,
            attribution = LyricsAttribution(id, id.name, isExternalLookup = external),
        )
    }

    @Test
    fun emitsEarlyPlainResultAndUpgradesToWordSynced() = runBlocking {
        val fastPlain = object : LyricsSource {
            override val id = LyricsSourceId.EmbeddedTags
            override val isExternalNetwork = false
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity): LyricsFetchResult {
                delay(10)
                return LyricsFetchResult.Found(doc(id, LyricsSyncMode.Plain, "Plain", false), 0.5f)
            }
        }
        val slowWord = object : LyricsSource {
            override val id = LyricsSourceId.LrcLib
            override val isExternalNetwork = true
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity): LyricsFetchResult {
                delay(60)
                return LyricsFetchResult.Found(doc(id, LyricsSyncMode.WordSynced, "Synced", true), 0.9f)
            }
        }

        val repo = LyricsRepository(listOf(fastPlain, slowWord), diskCache = LyricsDiskCache(tempFolder.root))
        val states = repo.observeLyrics(publicTelegramTrack(), LyricsSourceSettings(externalLookupEnabled = true)).toList()

        assertTrue(states.first() is LyricsLoadState.Loading)
        val readyStates = states.filterIsInstance<LyricsLoadState.Ready>()
        assertEquals(2, readyStates.size)
        assertEquals(LyricsSyncMode.Plain, readyStates[0].document.syncMode)
        assertTrue(readyStates[0].isUpgrading)
        assertEquals(LyricsSyncMode.WordSynced, readyStates[1].document.syncMode)
        assertFalse(readyStates[1].isUpgrading)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun concurrentSubscribersShareOriginalLookupAndKeepIndependentEarlyResultsAndCancellation() = runTest {
        val releaseWords = CompletableDeferred<Unit>()
        var calls = 0
        val plain = object : LyricsSource {
            override val id = LyricsSourceId.EmbeddedTags
            override val isExternalNetwork = false
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity) =
                LyricsFetchResult.Found(doc(id, LyricsSyncMode.Plain, "Plain", false), 0.5f)
        }
        val words = object : LyricsSource {
            override val id = LyricsSourceId.LrcLib
            override val isExternalNetwork = true
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity): LyricsFetchResult {
                calls++
                releaseWords.await()
                return LyricsFetchResult.Found(doc(id, LyricsSyncMode.WordSynced, "Synced", true), 0.9f)
            }
        }
        val repo = LyricsRepository(listOf(plain, words))
        val track = publicTelegramTrack()
        val settings = LyricsSourceSettings(externalLookupEnabled = true)
        val first = mutableListOf<LyricsLoadState>()
        val second = mutableListOf<LyricsLoadState>()
        val leaving = launch { repo.observeLyrics(track, settings).toList(first) }
        val staying = launch { repo.observeLyrics(track, settings).toList(second) }
        runCurrent()

        assertEquals(1, calls)
        assertTrue(first.filterIsInstance<LyricsLoadState.Ready>().single().isUpgrading)
        assertTrue(second.filterIsInstance<LyricsLoadState.Ready>().single().isUpgrading)
        leaving.cancelAndJoin()
        releaseWords.complete(Unit)
        staying.join()

        val final = second.last() as LyricsLoadState.Ready
        assertEquals(LyricsSyncMode.WordSynced, final.document.syncMode)
        assertFalse(final.isUpgrading)
        assertEquals(1, first.filterIsInstance<LyricsLoadState.Ready>().size)
        assertEquals(1, calls)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun retryAndAccountGenerationNeverJoinOldOriginalLookupAndLastPeerCancelsIt() = runTest {
        val calls = mutableListOf<String>()
        var cancellations = 0
        val source = object : LyricsSource {
            override val id = LyricsSourceId.LrcLib
            override val isExternalNetwork = true
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity): LyricsFetchResult {
                calls += identity.accountId
                try { awaitCancellation() } finally { cancellations++ }
            }
        }
        val repo = LyricsRepository(listOf(source))
        val settings = LyricsSourceSettings(externalLookupEnabled = true)
        val first = launch { repo.observeLyrics(publicTelegramTrack(), settings).toList() }
        val peer = launch { repo.observeLyrics(publicTelegramTrack(), settings).toList() }
        runCurrent()
        assertEquals(listOf("acc1"), calls)
        first.cancelAndJoin()
        assertEquals(0, cancellations)

        val retry = launch { repo.observeLyrics(publicTelegramTrack(), settings, forceRefresh = true).toList() }
        val otherAccount = launch { repo.observeLyrics(publicTelegramTrack("acc2"), settings).toList() }
        runCurrent()
        assertEquals(listOf("acc1", "acc1", "acc2"), calls)
        repo.clearAccountCacheOffMain("acc1")
        val afterClear = launch { repo.observeLyrics(publicTelegramTrack(), settings).toList() }
        val otherAccountPeer = launch { repo.observeLyrics(publicTelegramTrack("acc2"), settings).toList() }
        runCurrent()
        assertEquals(listOf("acc1", "acc1", "acc2", "acc1"), calls)

        peer.cancelAndJoin()
        runCurrent()
        assertEquals(1, cancellations)
        retry.cancelAndJoin()
        otherAccount.cancelAndJoin()
        runCurrent()
        assertEquals(2, cancellations)
        otherAccountPeer.cancelAndJoin()
        afterClear.cancelAndJoin()
        runCurrent()
        assertEquals(4, cancellations)
    }

    @Test
    fun completedOldLookupCannotReplaceRetriedLyricsInMemoryOrOnDisk() = runBlocking {
        val oldStarted = CompletableDeferred<Unit>()
        val finishOld = CompletableDeferred<Unit>()
        val calls = AtomicInteger()
        val source = object : LyricsSource {
            override val id = LyricsSourceId.LrcLib
            override val isExternalNetwork = true
            override fun supports(identity: TrackIdentity) = true

            override suspend fun fetch(identity: TrackIdentity): LyricsFetchResult {
                val lyric = if (calls.incrementAndGet() == 1) {
                    oldStarted.complete(Unit)
                    finishOld.await()
                    "Old lyric"
                } else {
                    "Fresh lyric"
                }
                return LyricsFetchResult.Found(doc(id, LyricsSyncMode.LineSynced, lyric, false), 0.95f)
            }
        }
        val disk = LyricsDiskCache(tempFolder.root)
        val settings = LyricsSourceSettings(externalLookupEnabled = true)
        val track = publicTelegramTrack()
        val repo = LyricsRepository(listOf(source), diskCache = disk, now = { 100_000L })
        val old = async { repo.observeLyrics(track, settings).toList().last() as LyricsLoadState.Ready }
        oldStarted.await()
        val retry = repo.observeLyrics(track, settings, forceRefresh = true).toList().last() as LyricsLoadState.Ready
        assertEquals("Fresh lyric", retry.document.lines.single().text)
        finishOld.complete(Unit)
        assertEquals("Old lyric", old.await().document.lines.single().text)

        val memoryHit = repo.observeLyrics(track, settings).toList().last() as LyricsLoadState.Ready
        val diskRepo = LyricsRepository(emptyList(), diskCache = disk, now = { 100_000L })
        val diskHit = diskRepo.observeLyrics(track, settings).toList().last() as LyricsLoadState.Ready
        assertEquals("Fresh lyric", memoryHit.document.lines.single().text)
        assertEquals("Fresh lyric", diskHit.document.lines.single().text)
        assertEquals(2, calls.get())
    }

    @Test
    fun verifiedLineTimingBeatsWeakWordMetadata() = runBlocking {
        val embedded = object : LyricsSource {
            override val id = LyricsSourceId.EmbeddedTags
            override val isExternalNetwork = false
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity): LyricsFetchResult {
                delay(10)
                return LyricsFetchResult.Found(doc(id, LyricsSyncMode.LineSynced, "Verified line", false), 0.95f)
            }
        }
        val weak = object : LyricsSource {
            override val id = LyricsSourceId.LrcLib
            override val isExternalNetwork = true
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity): LyricsFetchResult {
                delay(30)
                return LyricsFetchResult.Found(doc(id, LyricsSyncMode.WordSynced, "Weak candidate", true), 0.79f)
            }
        }
        val settings = LyricsSourceSettings(externalLookupEnabled = true)
        val states = LyricsRepository(listOf(embedded, weak)).observeLyrics(publicTelegramTrack(), settings).toList()
        assertTrue(states.filterIsInstance<LyricsLoadState.Ready>().all { it.document.attribution.sourceId == LyricsSourceId.EmbeddedTags })
    }

    @Test
    fun legacyCacheWithoutMetadataIsNotReused() = runBlocking {
        val track = publicTelegramTrack()
        val disk = LyricsDiskCache(tempFolder.root)
        val repo = LyricsRepository(emptyList(), diskCache = disk, now = { 1_000_000L })
        disk.put(repo.legacyCacheKey(track), doc(LyricsSourceId.LrcLib, LyricsSyncMode.LineSynced, "Old text", true), 60_000, 1_000_000L)
        val states = repo.observeLyrics(track, LyricsSourceSettings(externalLookupEnabled = true)).toList()
        assertTrue(states.none { it is LyricsLoadState.Ready })
    }

    @Test
    fun changedMetadataDoesNotReusePriorTrackHit() = runBlocking {
        var calls = 0
        val source = object : LyricsSource {
            override val id = LyricsSourceId.LrcLib
            override val isExternalNetwork = true
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity): LyricsFetchResult {
                calls++
                return LyricsFetchResult.Found(doc(id, LyricsSyncMode.Plain, identity.title, true))
            }
        }
        val repo = LyricsRepository(listOf(source), diskCache = LyricsDiskCache(tempFolder.root))
        val settings = LyricsSourceSettings(externalLookupEnabled = true)
        val track = publicTelegramTrack()
        repo.observeLyrics(track, settings).toList()
        repo.observeLyrics(track, settings).toList()
        repo.observeLyrics(track.copy(title = track.title + " (Slowed)"), settings).toList()
        assertEquals(2, calls)
    }

    @Test
    fun cachesHitsToDiskRespectsTtlNegativeCacheAndAccountIsolation() = runBlocking {
        var clock = 1_000_000L
        val calls = AtomicInteger(0)
        val source = object : LyricsSource {
            override val id = LyricsSourceId.LrcLib
            override val isExternalNetwork = true
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity): LyricsFetchResult {
                val n = calls.incrementAndGet()
                return if (n == 1) LyricsFetchResult.NotFound
                else LyricsFetchResult.Found(doc(id, LyricsSyncMode.LineSynced, "Cached ${identity.accountId}", true), 0.9f)
            }
        }
        val disk = LyricsDiskCache(tempFolder.root)
        val repo = LyricsRepository(listOf(source), diskCache = disk, now = { clock })
        val settings = LyricsSourceSettings(externalLookupEnabled = true)
        val trackAcc1 = publicTelegramTrack(accountId = "acc1")

        // First call -> NotFound (negative cached)
        val first = repo.observeLyrics(trackAcc1, settings).toList().last()
        assertEquals(LyricsLoadState.Unavailable(LyricsUnavailableReasonV2.NoText), first)
        assertEquals(1, calls.get())

        // Second call within negative TTL -> served from negative cache without hitting source
        val second = repo.observeLyrics(trackAcc1, settings).toList().last()
        assertEquals(LyricsLoadState.Unavailable(LyricsUnavailableReasonV2.NoText), second)
        assertEquals(1, calls.get())

        // Force refresh invalidates negative cache and fetches fresh lyrics
        val refreshed = repo.observeLyrics(trackAcc1, settings, forceRefresh = true).toList().last() as LyricsLoadState.Ready
        assertEquals("Cached acc1", refreshed.document.lines[0].text)
        assertEquals(2, calls.get())

        // Different account does not reuse acc1 cache
        val acc2Result = repo.observeLyrics(publicTelegramTrack(accountId = "acc2"), settings).toList().last() as LyricsLoadState.Ready
        assertEquals("Cached acc2", acc2Result.document.lines[0].text)
        assertEquals(3, calls.get())

        // New repo instance reads from disk cache without hitting source
        val repoFromDisk = LyricsRepository(listOf(source), diskCache = disk, now = { clock })
        val diskHit = repoFromDisk.observeLyrics(trackAcc1, settings).toList().last() as LyricsLoadState.Ready
        assertEquals("Cached acc1", diskHit.document.lines[0].text)
        assertEquals(3, calls.get())
    }

    @Test
    fun reportsExternalDisabledAndRestrictedPrivacyAppropriately() = runBlocking {
        val lrcLib = object : LyricsSource {
            override val id = LyricsSourceId.LrcLib
            override val isExternalNetwork = true
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity) = error("must not fetch")
        }
        val repo = LyricsRepository(listOf(lrcLib))

        val disabled = repo.observeLyrics(publicTelegramTrack(), LyricsSourceSettings(externalLookupEnabled = false)).toList().last()
        assertEquals(LyricsLoadState.Unavailable(LyricsUnavailableReasonV2.ExternalLookupDisabled), disabled)

        val unknownPrivacy = repo.observeLyrics(publicTelegramTrack(protectedChat = null), LyricsSourceSettings(externalLookupEnabled = true)).toList().last()
        assertEquals(LyricsLoadState.Unavailable(LyricsUnavailableReasonV2.RestrictedPrivacy), unknownPrivacy)
    }

    @Test
    fun clearCacheWhileRequestInFlightPreventsStaleRepopulation() = runBlocking {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val calls = AtomicInteger(0)
        val slowSource = object : LyricsSource {
            override val id = LyricsSourceId.LrcLib
            override val isExternalNetwork = true
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity): LyricsFetchResult {
                calls.incrementAndGet()
                gate.await()
                return LyricsFetchResult.Found(doc(id, LyricsSyncMode.LineSynced, "Old ${calls.get()}", true), 0.9f)
            }
        }
        val disk = LyricsDiskCache(tempFolder.root)
        val repo = LyricsRepository(listOf(slowSource), diskCache = disk)
        val track = publicTelegramTrack()
        val settings = LyricsSourceSettings(externalLookupEnabled = true)

        val job = launch {
            repo.observeLyrics(track, settings).toList()
        }
        kotlinx.coroutines.delay(20)
        repo.clearCacheOffMain()
        gate.complete(Unit)
        job.join()

        // Next call must NOT read stale entry from memory or disk cache; it must query source again.
        val next = repo.observeLyrics(track, settings).toList().last() as LyricsLoadState.Ready
        assertEquals(2, calls.get())
        assertEquals("Old 2", next.document.lines[0].text)
    }

    @Test
    fun negativeCacheBypassesWhenOptInOrPrivacyChangesAndDiskPromotionPreservesTtl() = runBlocking {
        var clock = 1_000_000L
        val calls = AtomicInteger(0)
        val source = object : LyricsSource {
            override val id = LyricsSourceId.LrcLib
            override val isExternalNetwork = true
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity): LyricsFetchResult {
                val n = calls.incrementAndGet()
                return if (n == 1) LyricsFetchResult.Found(doc(id, LyricsSyncMode.LineSynced, "Line $n", true), 0.9f)
                else LyricsFetchResult.Found(doc(id, LyricsSyncMode.LineSynced, "Refreshed $n", true), 0.9f)
            }
        }
        val disk = LyricsDiskCache(tempFolder.root)
        val track = publicTelegramTrack()
        val offSettings = LyricsSourceSettings(externalLookupEnabled = false)
        val onSettings = LyricsSourceSettings(externalLookupEnabled = true)

        // With opt-in disabled, returns ExternalLookupDisabled (does not poison negative cache for opt-in enabled)
        val repo1 = LyricsRepository(listOf(source), diskCache = disk, now = { clock })
        assertEquals(
            LyricsLoadState.Unavailable(LyricsUnavailableReasonV2.ExternalLookupDisabled),
            repo1.observeLyrics(track, offSettings).toList().last(),
        )
        assertEquals(0, calls.get())

        // Enabling opt-in immediately fetches from source
        val hit1 = repo1.observeLyrics(track, onSettings).toList().last() as LyricsLoadState.Ready
        assertEquals("Line 1", hit1.document.lines[0].text)
        assertEquals(1, calls.get())

        // Promote from disk into a fresh repo near end of 7-day TTL (6 days + 23h later)
        clock += (7L * 24 * 60 * 60_000L) - 60_000L
        val repo2 = LyricsRepository(listOf(source), diskCache = disk, now = { clock })
        val promoted = repo2.observeLyrics(track, onSettings).toList().last() as LyricsLoadState.Ready
        assertEquals("Line 1", promoted.document.lines[0].text)
        assertEquals(1, calls.get())

        // 2 minutes later (past original 7-day TTL): promoted memory entry must expire, not extend TTL!
        clock += 120_000L
        val expired = repo2.observeLyrics(track, onSettings).toList().last() as LyricsLoadState.Ready
        assertEquals("Refreshed 2", expired.document.lines[0].text)
        assertEquals(2, calls.get())
    }

    private fun yandexCatalogTrack(
        accountId: String = "ym1",
        trackId: String = "998877",
        systemPrivate: Boolean = false,
        protectedChat: Boolean? = false,
    ) = TrackIdentity(
        playbackKey = "ym:$trackId",
        accountId = accountId,
        audioSource = TrackAudioSource.YandexMusic,
        providerTrackId = trackId,
        title = "Midnight City",
        artist = "M83",
        album = "Hurry Up",
        durationMs = 243_000L,
        localFilePath = null,
        privacy = TrackPrivacyFlags(
            systemPrivate = systemPrivate,
            protectedChat = protectedChat,
            isRestrictedCatalog = true,
        ),
    )

    @Test
    fun yandexCatalogTrackFallsBackToLrcLibWhenYandexHasNoTextOrFails() = runBlocking {
        val track = yandexCatalogTrack()
        val settings = LyricsSourceSettings(externalLookupEnabled = true)
        for (ymOutcome in listOf(
            LyricsFetchResult.NotFound,
            LyricsFetchResult.Unavailable(retryable = true),
            LyricsFetchResult.AuthRequired,
        )) {
            val lrcCalls = AtomicInteger(0)
            val yandex = object : LyricsSource {
                override val id = LyricsSourceId.YandexMusic
                override val isExternalNetwork = false
                override fun supports(identity: TrackIdentity) = true
                override suspend fun fetch(identity: TrackIdentity) = ymOutcome
            }
            val lrcLib = object : LyricsSource {
                override val id = LyricsSourceId.LrcLib
                override val isExternalNetwork = true
                override fun supports(identity: TrackIdentity) = true
                override suspend fun fetch(identity: TrackIdentity): LyricsFetchResult {
                    lrcCalls.incrementAndGet()
                    return LyricsFetchResult.Found(doc(id, LyricsSyncMode.LineSynced, "From LRCLIB", true), 0.9f)
                }
            }
            val repo = LyricsRepository(listOf(yandex, lrcLib), diskCache = LyricsDiskCache(tempFolder.newFolder()))
            val state = repo.observeLyrics(track, settings).toList().last() as LyricsLoadState.Ready
            assertEquals(LyricsSourceId.LrcLib, state.document.attribution.sourceId)
            assertEquals("From LRCLIB", state.document.lines.single().text)
            assertEquals(1, lrcCalls.get())
        }
    }

    @Test
    fun yandexCatalogTrackPreservesRankingUpgradeAndUnavailableReasons() = runBlocking {
        val track = yandexCatalogTrack()
        val settings = LyricsSourceSettings(externalLookupEnabled = true)

        // Yandex Plain + LRCLIB WordSynced -> emits Plain then upgrades to WordSynced
        val yandexPlain = object : LyricsSource {
            override val id = LyricsSourceId.YandexMusic
            override val isExternalNetwork = false
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity): LyricsFetchResult {
                delay(10)
                return LyricsFetchResult.Found(doc(id, LyricsSyncMode.Plain, "Yandex plain", false), 1f)
            }
        }
        val lrcWord = object : LyricsSource {
            override val id = LyricsSourceId.LrcLib
            override val isExternalNetwork = true
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity): LyricsFetchResult {
                delay(40)
                return LyricsFetchResult.Found(doc(id, LyricsSyncMode.WordSynced, "LRCLIB word", true), 0.9f)
            }
        }
        val upgradeRepo = LyricsRepository(listOf(yandexPlain, lrcWord))
        val ready = upgradeRepo.observeLyrics(track, settings).toList().filterIsInstance<LyricsLoadState.Ready>()
        assertEquals(2, ready.size)
        assertEquals(LyricsSourceId.YandexMusic, ready[0].document.attribution.sourceId)
        assertEquals(LyricsSourceId.LrcLib, ready[1].document.attribution.sourceId)

        // Both fail: AuthRequired + NotFound -> NotSignedIn; Retryable + NotFound -> Failed (and stays Failed in backoff)
        val authRepo = LyricsRepository(
            listOf(
                object : LyricsSource {
                    override val id = LyricsSourceId.YandexMusic
                    override val isExternalNetwork = false
                    override fun supports(identity: TrackIdentity) = true
                    override suspend fun fetch(identity: TrackIdentity) = LyricsFetchResult.AuthRequired
                },
                object : LyricsSource {
                    override val id = LyricsSourceId.LrcLib
                    override val isExternalNetwork = true
                    override fun supports(identity: TrackIdentity) = true
                    override suspend fun fetch(identity: TrackIdentity) = LyricsFetchResult.NotFound
                },
            ),
        )
        assertEquals(
            LyricsLoadState.Unavailable(LyricsUnavailableReasonV2.NotSignedIn),
            authRepo.observeLyrics(track, settings).toList().last(),
        )

        var clock = 10_000L
        val retryCalls = AtomicInteger(0)
        val retryRepo = LyricsRepository(
            sources = listOf(
                object : LyricsSource {
                    override val id = LyricsSourceId.YandexMusic
                    override val isExternalNetwork = false
                    override fun supports(identity: TrackIdentity) = true
                    override suspend fun fetch(identity: TrackIdentity): LyricsFetchResult {
                        retryCalls.incrementAndGet()
                        return LyricsFetchResult.Unavailable(retryable = true)
                    }
                },
                object : LyricsSource {
                    override val id = LyricsSourceId.LrcLib
                    override val isExternalNetwork = true
                    override fun supports(identity: TrackIdentity) = true
                    override suspend fun fetch(identity: TrackIdentity) = LyricsFetchResult.NotFound
                },
            ),
            now = { clock },
        )
        assertEquals(
            LyricsLoadState.Unavailable(LyricsUnavailableReasonV2.Failed),
            retryRepo.observeLyrics(track, settings).toList().last(),
        )
        clock += 5_000L
        assertEquals(
            LyricsLoadState.Unavailable(LyricsUnavailableReasonV2.Failed),
            retryRepo.observeLyrics(track, settings).toList().last(),
        )
        assertEquals(2, retryCalls.get())
    }

    @Test
    fun yandexCatalogRespectsOptOutSourceTogglePrivacyAndCache() = runBlocking {
        val track = yandexCatalogTrack()
        val disk = LyricsDiskCache(tempFolder.newFolder())
        val lrcCalls = AtomicInteger(0)
        val yandexNotFound = object : LyricsSource {
            override val id = LyricsSourceId.YandexMusic
            override val isExternalNetwork = false
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity) = LyricsFetchResult.NotFound
        }
        val lrcLib = object : LyricsSource {
            override val id = LyricsSourceId.LrcLib
            override val isExternalNetwork = true
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity): LyricsFetchResult {
                val n = lrcCalls.incrementAndGet()
                return LyricsFetchResult.Found(doc(id, LyricsSyncMode.LineSynced, "Cached $n", true), 0.9f)
            }
        }
        val repo = LyricsRepository(listOf(yandexNotFound, lrcLib), diskCache = disk, now = { 100_000L })

        // 1) Populate external cache with opt-in enabled
        val populated = repo.observeLyrics(track, LyricsSourceSettings(externalLookupEnabled = true)).toList().last() as LyricsLoadState.Ready
        assertEquals("Cached 1", populated.document.lines.single().text)
        assertEquals(1, lrcCalls.get())

        // 2) Opt-out must NOT read external cache or call LRCLIB
        assertEquals(
            LyricsLoadState.Unavailable(LyricsUnavailableReasonV2.ExternalLookupDisabled),
            repo.observeLyrics(track, LyricsSourceSettings(externalLookupEnabled = false)).toList().last(),
        )
        assertEquals(1, lrcCalls.get())

        // 3) lrcLibEnabled = false must NOT read LRCLIB cache or call LRCLIB
        assertEquals(
            LyricsLoadState.Unavailable(LyricsUnavailableReasonV2.NoText),
            repo.observeLyrics(track, LyricsSourceSettings(externalLookupEnabled = true, lrcLibEnabled = false)).toList().last(),
        )
        assertEquals(1, lrcCalls.get())

        // 4) Warm disk cache hit when opt-in re-enabled (fresh repo instance)
        val warmRepo = LyricsRepository(listOf(yandexNotFound, lrcLib), diskCache = disk, now = { 100_000L })
        val warm = warmRepo.observeLyrics(track, LyricsSourceSettings(externalLookupEnabled = true)).toList().last() as LyricsLoadState.Ready
        assertEquals("Cached 1", warm.document.lines.single().text)
        assertEquals(1, lrcCalls.get())

        // 5) Private / protected / unknown-privacy Yandex tracks stay blocked from LRCLIB
        for (blocked in listOf(
            yandexCatalogTrack(trackId = "p1", systemPrivate = true),
            yandexCatalogTrack(trackId = "p2", protectedChat = true),
            yandexCatalogTrack(trackId = "p3", protectedChat = null),
        )) {
            assertEquals(
                LyricsLoadState.Unavailable(LyricsUnavailableReasonV2.RestrictedPrivacy),
                warmRepo.observeLyrics(blocked, LyricsSourceSettings(externalLookupEnabled = true)).toList().last(),
            )
        }
        assertEquals(1, lrcCalls.get())
    }
    @Test
    fun alternativesRunOnlyAfterMissStopAtHitAndCacheOriginalTrack() = runBlocking {
        val track = publicTelegramTrack().copy(artist = "Title", title = "Artist")
        var originalCalls = 0
        var alternateCalls = 0
        var originalFound = true
        val source = object : LyricsSource, AlternateLyricsSource {
            override val id = LyricsSourceId.LrcLib
            override val isExternalNetwork = true
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity): LyricsFetchResult {
                originalCalls++
                return if (originalFound) LyricsFetchResult.Found(doc(id, LyricsSyncMode.Plain, "original", true))
                    else LyricsFetchResult.NotFound
            }
            override suspend fun fetchAlternative(identity: TrackIdentity): LyricsFetchResult {
                alternateCalls++
                return LyricsFetchResult.Found(doc(id, LyricsSyncMode.Plain, "alternative", true))
            }
        }
        val settings = LyricsSourceSettings(externalLookupEnabled = true)
        val fast = LyricsRepository(listOf(source))
        fast.observeLyrics(track, settings).toList()
        assertEquals(1, originalCalls)
        assertEquals(0, alternateCalls)
        originalFound = false
        val fallback = LyricsRepository(listOf(source))
        val first = fallback.observeLyrics(track, settings).toList().last()
        assertTrue(first is LyricsLoadState.Ready)
        assertEquals(1, alternateCalls)
        fallback.observeLyrics(track, settings).toList()
        assertEquals(2, originalCalls)
        assertEquals(1, alternateCalls)
    }

    @Test
    fun alternateRequestBudgetAndRetryableFailureDoNotBecomeNoText() = runBlocking {
        val track = publicTelegramTrack().copy(artist = "", title = "one two three four five six seven eight nine ten")
        var calls = 0
        val source = object : LyricsSource, AlternateLyricsSource {
            override val id = LyricsSourceId.LrcLib
            override val isExternalNetwork = true
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity) = LyricsFetchResult.NotFound
            override suspend fun fetchAlternative(identity: TrackIdentity): LyricsFetchResult {
                calls++
                return LyricsFetchResult.NotFound
            }
        }
        val result = LyricsRepository(listOf(source)).observeLyrics(track, LyricsSourceSettings(externalLookupEnabled = true)).toList().last()
        assertEquals(12, calls)
        assertEquals(LyricsLoadState.Unavailable(LyricsUnavailableReasonV2.Failed), result)
    }

    @Test
    fun alternateRateLimitStopsSearchAndReportsFailure() = runBlocking {
        val track = publicTelegramTrack().copy(artist = "", title = "Eminem Mockingbird")
        var calls = 0
        val source = object : LyricsSource, AlternateLyricsSource {
            override val id = LyricsSourceId.LrcLib
            override val isExternalNetwork = true
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity) = LyricsFetchResult.NotFound
            override suspend fun fetchAlternative(identity: TrackIdentity): LyricsFetchResult {
                calls++
                return LyricsFetchResult.Unavailable(retryable = true, retryAfterMs = 30_000)
            }
        }
        val repo = LyricsRepository(listOf(source))
        val settings = LyricsSourceSettings(externalLookupEnabled = true)
        assertEquals(LyricsLoadState.Unavailable(LyricsUnavailableReasonV2.Failed), repo.observeLyrics(track, settings).toList().last())
        assertEquals(1, calls)
    }

    @Test
    fun cancellationStopsAlternateLookupWithoutCachingMiss() = runBlocking {
        val track = publicTelegramTrack().copy(artist = "", title = "Eminem Mockingbird")
        val entered = kotlinx.coroutines.CompletableDeferred<Unit>()
        var calls = 0
        val source = object : LyricsSource, AlternateLyricsSource {
            override val id = LyricsSourceId.LrcLib
            override val isExternalNetwork = true
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity) = LyricsFetchResult.NotFound
            override suspend fun fetchAlternative(identity: TrackIdentity): LyricsFetchResult {
                calls++
                if (calls == 1) { entered.complete(Unit); kotlinx.coroutines.awaitCancellation() }
                return LyricsFetchResult.NotFound
            }
        }
        val repo = LyricsRepository(listOf(source))
        val settings = LyricsSourceSettings(externalLookupEnabled = true)
        val job = launch { repo.observeLyrics(track, settings).toList() }
        entered.await()
        job.cancel()
        job.join()
        repo.observeLyrics(track, settings).toList()
        assertTrue(calls > 1)
    }

    @Test
    fun alternateDeadlineCancelsActualHttpAndDoesNotCacheFailure() = runBlocking {
        val server = java.net.ServerSocket(0)
        server.soTimeout = 5_000
        val closed = java.util.concurrent.CountDownLatch(1)
        val worker = Thread {
            try {
                server.accept().use { socket ->
                    socket.soTimeout = 4_000
                    val reader = socket.getInputStream().bufferedReader()
                    while (true) { if (reader.readLine().isNullOrEmpty()) break }
                    if (reader.read() == -1) closed.countDown()
                }
            } catch (_: Exception) { }
        }.apply { isDaemon = true; start() }
        val track = publicTelegramTrack().copy(artist = "", title = "Eminem Mockingbird")
        var calls = 0
        val source = object : LyricsSource, AlternateLyricsSource {
            override val id = LyricsSourceId.LrcLib
            override val isExternalNetwork = true
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity) = LyricsFetchResult.NotFound
            override suspend fun fetchAlternative(identity: TrackIdentity): LyricsFetchResult {
                calls++
                LrcLibLyricsSource.DEFAULT_HTTP_CLIENT.get("http://127.0.0.1:${server.localPort}/", "test")
                return LyricsFetchResult.NotFound
            }
        }
        try {
            val repo = LyricsRepository(listOf(source), alternateTimeoutMs = 800)
            val start = System.nanoTime()
            val result = repo.observeLyrics(track, LyricsSourceSettings(externalLookupEnabled = true)).toList().last()
            assertEquals(LyricsLoadState.Unavailable(LyricsUnavailableReasonV2.Failed), result)
            assertTrue((System.nanoTime() - start) / 1_000_000 < 3_000)
            assertTrue(closed.await(3, java.util.concurrent.TimeUnit.SECONDS))
            assertEquals(1, calls)
        } finally { server.close() }
    }

    @Test
    fun totalDeadlineStopsOriginalSearchWithoutNegativeCache() = runBlocking {
        var calls = 0
        val source = object : LyricsSource {
            override val id = LyricsSourceId.LrcLib
            override val isExternalNetwork = true
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity): LyricsFetchResult {
                calls++
                kotlinx.coroutines.awaitCancellation()
            }
        }
        val repo = LyricsRepository(listOf(source), totalTimeoutMs = 50)
        val settings = LyricsSourceSettings(externalLookupEnabled = true)
        val track = publicTelegramTrack()
        repeat(2) {
            assertEquals(LyricsLoadState.Unavailable(LyricsUnavailableReasonV2.Failed), repo.observeLyrics(track, settings).toList().last())
        }
        assertEquals(2, calls)
    }

    @Test
    fun actualLrcLibAdapterUsesAlternatesAfterOriginalMissAndCachesHit() = runBlocking {
        var calls = 0
        val source = LrcLibLyricsSource(isExternalLookupEnabled = { true }, http = LrcLibHttpClient { url, _ ->
            calls++
            val decoded = java.net.URLDecoder.decode(url, "UTF-8")
            when {
                "/api/get?" in decoded -> LrcLibHttpResponse(404, "")
                "track_name=Mockingbird&artist_name=Eminem" in decoded -> LrcLibHttpResponse(200,
                    """[{"trackName":"Mockingbird","artistName":"Eminem","plainLyrics":"A real lyric"}]""")
                else -> LrcLibHttpResponse(200, "[]")
            }
        })
        val track = publicTelegramTrack().copy(artist = "", title = "Eminem - Mockingbird.mp3", album = "", durationMs = 0)
        val repo = LyricsRepository(listOf(source))
        val settings = LyricsSourceSettings(externalLookupEnabled = true)
        val first = repo.observeLyrics(track, settings).toList().last() as LyricsLoadState.Ready
        assertEquals("A real lyric", first.document.lines.single().text)
        assertEquals(5, calls)
        repo.observeLyrics(track, settings).toList()
        assertEquals(5, calls)
    }

    @Test
    fun yandexAuthDoesNotSuppressSuccessfulLrcLibAlternative() = runBlocking {
        val yandex = object : LyricsSource {
            override val id = LyricsSourceId.YandexMusic
            override val isExternalNetwork = false
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity) = LyricsFetchResult.AuthRequired
        }
        var alternatives = 0
        val external = object : LyricsSource, AlternateLyricsSource {
            override val id = LyricsSourceId.LrcLib
            override val isExternalNetwork = true
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity) = LyricsFetchResult.NotFound
            override suspend fun fetchAlternative(identity: TrackIdentity): LyricsFetchResult {
                alternatives++
                return LyricsFetchResult.Found(doc(id, LyricsSyncMode.Plain, "text", true))
            }
        }
        val track = publicTelegramTrack().copy(audioSource = TrackAudioSource.YandexMusic, artist = "", title = "Artist Song")
        val state = LyricsRepository(listOf(yandex, external)).observeLyrics(track, LyricsSourceSettings(externalLookupEnabled = true)).toList().last()
        assertTrue(state is LyricsLoadState.Ready)
        assertEquals(1, alternatives)
    }

    @Test
    fun emptyFoundIsNotAccepted() = runBlocking {
        val source = object : LyricsSource {
            override val id = LyricsSourceId.LrcLib
            override val isExternalNetwork = true
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity): LyricsFetchResult = LyricsFetchResult.Found(
                LyricsDocument(syncMode = LyricsSyncMode.Plain, lines = emptyList(), plainText = null,
                    attribution = LyricsAttribution(id, "LRCLIB", isExternalLookup = true)))
        }
        val state = LyricsRepository(listOf(source)).observeLyrics(publicTelegramTrack(), LyricsSourceSettings(externalLookupEnabled = true)).toList().last()
        assertEquals(LyricsLoadState.Unavailable(LyricsUnavailableReasonV2.NoText), state)
    }

    @Test
    fun actualAdapterOriginalHitMakesOnlyOneHttpRequest() = runBlocking {
        var calls = 0
        val source = LrcLibLyricsSource(isExternalLookupEnabled = { true }, http = LrcLibHttpClient { _, _ ->
            calls++
            LrcLibHttpResponse(200, """{"trackName":"Midnight City","artistName":"M83","albumName":"Hurry Up","duration":243,"plainLyrics":"A real lyric"}""")
        })
        val track = publicTelegramTrack().copy(album = "Hurry Up")
        val result = LyricsRepository(listOf(source)).observeLyrics(track, LyricsSourceSettings(externalLookupEnabled = true)).toList().last()
        assertTrue(result is LyricsLoadState.Ready)
        assertEquals(1, calls)
    }

    @Test
    fun versionRemovedFromFilenameDoesNotTransferTimings() = runBlocking {
        val source = object : LyricsSource, AlternateLyricsSource {
            override val id = LyricsSourceId.LrcLib
            override val isExternalNetwork = true
            override fun supports(identity: TrackIdentity) = true
            override suspend fun fetch(identity: TrackIdentity) = LyricsFetchResult.NotFound
            override suspend fun fetchAlternative(identity: TrackIdentity): LyricsFetchResult =
                LyricsFetchResult.Found(doc(id, LyricsSyncMode.LineSynced, "text", true))
        }
        val track = publicTelegramTrack().copy(artist = "", title = "unknown", localFilePath = "/music/Artist - Song (Slowed).mp3")
        val state = LyricsRepository(listOf(source)).observeLyrics(track, LyricsSourceSettings(externalLookupEnabled = true)).toList().last() as LyricsLoadState.Ready
        assertEquals(LyricsSyncMode.Plain, state.document.syncMode)
        assertEquals(null, state.document.lines.single().startMs)
    }

}
