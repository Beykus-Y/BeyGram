package com.beykus.beygram.ui.screens.music

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.*
import com.beykus.beygram.data.music.*
import com.beykus.beygram.domain.repository.TelegramRepository
import com.beykus.beygram.playback.PlaybackOrigin
import com.beykus.beygram.playback.PlaybackEngine
import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.playback.PlaybackQueueSource
import com.beykus.beygram.playback.PlaybackRepeatMode
import com.beykus.beygram.domain.model.ChatPreview
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.data.music.provider.*
import com.beykus.beygram.data.unavailable.UnavailableTelegramRepository
import com.beykus.beygram.ui.screens.music.yandex.YandexWaveHeroStage
import com.beykus.beygram.ui.screens.music.yandex.yandexLibraryContentItems
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.flow.MutableStateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.tokensFor
import java.io.File
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith

/** Real MyMusicScreen + real persisted library on an isolated emulator. No TDLib session or online provider. */
@RunWith(AndroidJUnit4::class)
class SimpleMusicRouteNativeTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val testName = org.junit.rules.TestName()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = instrumentation.targetContext
    private val account get() = "offline-listening-stage-" + testName.methodName
    private lateinit var previous: MusicHomeMode
    private var initialized = false
    private val settings = AtomicInteger()
    private val favorites = CopyOnWriteArrayList<String>()
    private val lookedUp = CopyOnWriteArrayList<Long>()

    private val tracks get() = listOf(
        (if (testName.methodName == "compactLargeText") "Long Way Home: Letters from the Other Coast" else "Long Way Home") to "Mira Vale",
        "Late Night Radio" to "Juniper Club",
        "Soft Focus" to "Cloud Studies",
        "Coastal Line" to "Field Guides",
        "Night Swim" to "Dawn Society",
        "Silver Air" to "Hana Bloom",
        "Blue Hour" to "June Echo",
        "Half Awake" to (if (testName.methodName.startsWith("knownArtist")) "Mira Vale" else "Minor Atlas"),
    )

    @Before fun seedFixture() {
        Assume.assumeTrue(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        previous = MusicHomeModeStore.read(ctx)
        MusicHomeModeStore.write(ctx, MusicHomeMode.Simple)
        initialized = true
        val repo = MusicLibraries.get(ctx)
        runBlocking {
            repo.setActiveAccount(account)
            tracks.forEachIndexed { index, (title, artist) ->
                repo.addTrack(MUSIC_FAVORITES_PLAYLIST_ID, PlaylistTrack(
                    "fixture-$index", title, artist, "", 164 + (index * 23) % 161,
                    PlaybackOrigin(-2026L - index, index.toLong() + 1, account), index.toLong(),
                ))
            }
        }
    }

    @After fun restore() {
        if (initialized) {
            instrumentation.runOnMainSync { PlaybackEngine.clear() }
            MusicHomeModeStore.write(ctx, previous)
        }
    }

    @Test fun m2Light() = verify(DesignStyle.Material2, ThemeMode.Light, "simple-m2-light")
    @Test fun m3Light() = verify(DesignStyle.Material3, ThemeMode.Light, "simple-m3-light")
    @Test fun m3Dark() = verify(DesignStyle.Material3, ThemeMode.Dark, "simple-m3-dark")
    @Test fun glassLight() = verify(DesignStyle.LiquidGlass, ThemeMode.Light, "simple-glass-light")
    @Test fun glassAmoled() = verify(DesignStyle.LiquidGlass, ThemeMode.Amoled, "simple-glass-amoled")
    @Test fun compactLargeText() = verify(DesignStyle.LiquidGlass, ThemeMode.Amoled, "simple-glass-scale2", 2f)
    @Test fun modeWriteIsDurableAndDoesNotMutateAdvancedSelectedSource() {
        val source = MusicHomeSourceStore.read(ctx)
        MusicHomeModeStore.write(ctx, MusicHomeMode.Advanced)
        Assert.assertEquals(MusicHomeMode.Advanced, MusicHomeModeStore.read(ctx))
        MusicHomeModeStore.write(ctx, MusicHomeMode.Simple)
        Assert.assertEquals(MusicHomeMode.Simple, MusicHomeModeStore.read(ctx))
        Assert.assertEquals(source, MusicHomeSourceStore.read(ctx))
    }


    @Test fun knownArtistDiscovery() = verifyKnownArtistDiscovery(1f, "simple-known-artists")
    @Test fun knownArtistDiscoveryLargeText() = verifyKnownArtistDiscovery(2f, "simple-known-artists-scale2")

    private fun verifyKnownArtistDiscovery(scale: Float, file: String) {
        render(DesignStyle.LiquidGlass, ThemeMode.Amoled, scale, canResolve = true)
        compose.onNodeWithTag("simple-personal-wave", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("simple-home-tracks").performScrollToNode(hasTestTag("simple-discovery"))
        compose.onNodeWithText(ctx.getString(R.string.simple_home_known_artists)).assertIsDisplayed()
        val eighth = compose.onNodeWithText("Half Awake").assertIsDisplayed().assertHasClickAction()
        compose.onAllNodesWithText("Half Awake").assertCountEquals(1)
        saveFrame(file)
        eighth.performClick()
        compose.waitUntil(7_500) { lookedUp.isNotEmpty() }
        Assert.assertEquals(setOf(-2033L), lookedUp.toSet())
        Assert.assertNull(PlaybackEngine.state.value.item)
    }

    @Test fun waveActionWithNoTracksIsExplicitAndSingleWhileStarting() {
        val clicks = AtomicInteger()
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                val design = remember { designFor(DesignStyle.LiquidGlass, GlassQuality.Balanced, NavigationPlacement.Pinned) }
                BeyGramTheme(darkTheme = true, tokens = tokensFor(ThemePreset.Warm, ThemeMode.Amoled, false), design = design) {
                    var starting by remember { mutableStateOf(false) }
                    SimpleMusicHome(
                        recordings = emptyList(), featured = null, loading = false, storageError = false,
                        stateFor = { SimpleTrackAction.Play }, localCoverFor = { null }, recommendations = emptyList(),
                        waveStarting = starting, waveFailed = false, onWave = { clicks.incrementAndGet(); starting = true },
                        onRetry = {}, onBack = {}, onSearch = {}, onSettings = {}, onFavorites = {}, onPlay = { _, _ -> },
                        bottomBar = {},
                    )
                }
            }
        }
        val wave = compose.onNodeWithTag("simple-personal-wave")
            .assertIsDisplayed().assertIsEnabled().assertHeightIsAtLeast(48.dp)
        Assert.assertEquals(0, clicks.get())
        saveFrame("simple-wave-control-scale2")
        wave.performClick().assertIsNotEnabled()
        Assert.assertEquals(1, clicks.get())
    }

    @Test fun exactPlayAndUnavailableFeedback() {
        render(DesignStyle.LiquidGlass, ThemeMode.Amoled, 1f, canResolve = true)
        compose.onNodeWithTag("simple-feature-action").assertIsDisplayed().assertHasClickAction().performClick()
        compose.onNodeWithText(ctx.getString(R.string.simple_home_play_failed), useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText(ctx.getString(R.string.simple_home_retry_track), useUnmergedTree = true).assertIsDisplayed()
        Assert.assertEquals(setOf(-2026L), lookedUp.toSet())
        Assert.assertNull(PlaybackEngine.state.value.item)
    }

    @Test fun actualLocalAlbumArtwork() {
        val cover = fixtureCover("cover-stage-long-way.png", 0xFFE7AF81.toInt())
        val wav = File(ctx.cacheDir, "stage-fixture-silent.wav").apply {
            val samples = 4 * 8_000
            val out = ByteBuffer.allocate(44 + samples * 2).order(ByteOrder.LITTLE_ENDIAN)
            out.put("RIFF".toByteArray()).putInt(36 + samples * 2).put("WAVEfmt ".toByteArray())
                .putInt(16).putShort(1).putShort(1).putInt(8_000).putInt(16_000)
                .putShort(2).putShort(16).put("data".toByteArray()).putInt(samples * 2)
            writeBytes(out.array())
        }
        instrumentation.runOnMainSync {
            val item = PlaybackItem("offline-stage-cover", MediaKind.Audio, wav.absolutePath, "Long Way Home", 4,
                origin = PlaybackOrigin(-2026L, 1, account), artworkPath = cover, performer = "Mira Vale")
            PlaybackEngine.setActiveAccount(account)
            PlaybackEngine.restoreQueue(ctx, listOf(item), 0, PlaybackQueueSource(
                account, { id -> MutableStateFlow(MediaFileState(id)) }, {}
            ), 0, false, PlaybackRepeatMode.Off)
        }
        render(DesignStyle.LiquidGlass, ThemeMode.Amoled, 1f)
        compose.waitUntil(7_500) {
            compose.onAllNodesWithTag("simple-cached-cover", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("simple-cached-cover", useUnmergedTree = true).assertIsDisplayed()
        assertPinnedLayout()
        saveFrame("simple-glass-local-cover", requireLocalCoverPixels = true)
        val finalTitle = tracks.last().first
        compose.onNodeWithTag("simple-home-tracks").performScrollToIndex(tracks.size + 1)
        compose.onNodeWithText(finalTitle).assertIsDisplayed().assertHasClickAction()
        val finalRow = compose.onNodeWithText(finalTitle).fetchSemanticsNode().boundsInRoot
        val dock = compose.onNodeWithTag(MusicPlayerLocalInsetTag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        Assert.assertTrue("The last track can scroll above the dock", finalRow.bottom <= dock.top + 1f)
    }

    @Test fun advancedYandexReference() {
        MusicHomeModeStore.write(ctx, MusicHomeMode.Advanced)
        val covers = listOf(
            fixtureCover("yandex-fixture-collection-a.png", 0xFFE7AF81.toInt()),
            fixtureCover("yandex-fixture-collection-b.png", 0xFF92B4DF.toInt()),
        )
        val host = object : ProviderMusicHost {
            @Composable override fun tabLabel() = stringResource(R.string.yandex_tab_label)
            @Composable override fun rememberLibraryAccount() = MusicProviderAccount("fixture", "Offline", true)
            @Composable override fun isRefreshing() = false
            override fun refresh() = Unit
            @Composable override fun SearchResults(query: String, onPlay: ((List<ProviderTrack>, Int) -> Unit)?,
                limit: Int?, onMore: (() -> Unit)?) = Unit
            @Composable override fun CollectionScreen(ref: String, onBack: () -> Unit, onOpenCollection: (String) -> Unit) = Unit
            override fun albumRef(albumId: String) = albumId
            override fun artistRef(artistId: String) = artistId
            override fun playlistRef(playlist: ProviderPlaylist) = playlist.kind
            override fun LazyListScope.libraryItems(account: MusicProviderAccount?, columns: Int,
                onPlay: ((List<ProviderTrack>, Int) -> Unit)?, onSignIn: () -> Unit, onOpenCollection: ((String) -> Unit)?,
                topInset: Dp) {
                item("native-yandex-hero") {
                    YandexWaveHeroStage(topInset, starting = false, active = false, playing = false,
                        subtitle = "Music in your mood", onPrimaryAction = {}, onSettings = {}, onDescribe = {},
                        deterministicTimeSec = 1.4f)
                }
                yandexLibraryContentItems(
                    likedCount = tracks.size,
                    playlists = listOf(
                        ProviderPlaylist("fixture-1", "After dark", 4, covers[0], true),
                        ProviderPlaylist("fixture-2", "Slow start", 4, covers[1], true),
                    ),
                    albums = emptyList(),
                    likedPreview = tracks.mapIndexed { i, (title, artist) ->
                        ProviderTrack("stage-$i", title, listOf(artist), null, 150_000L, covers[i % 2], true)
                    },
                    showFilterToggle = true, filterOpen = false, filterQuery = "",
                    onToggleFilter = {}, onFilterQueryChange = {}, canCreatePlaylist = true, onCreatePlaylist = {},
                    onOpenLiked = {}, onPlayLiked = {}, onOpenPlaylist = {}, onOpenAlbum = {},
                    onPlayLikedPreview = { _, _ -> }, onShowAllLiked = {}, coverForUrl = { it },
                )
            }
        }
        val sc = object : ProviderMusicHost by host {
            @Composable override fun tabLabel() = stringResource(R.string.soundcloud_tab_label)
        }
        render(DesignStyle.LiquidGlass, ThemeMode.Amoled, 1f, preview = AdvancedMusicPreviewHosts(host, sc, MusicHomeSource.Provider))
        compose.onNodeWithText(ctx.getString(R.string.yandex_wave_title), useUnmergedTree = true).assertExists()
        // Let asynchronous file decode and Compose's artwork fade settle without reading a remote provider.
        Thread.sleep(1100)
        saveFrame("advanced-yandex-glass-amoled")
    }

    private fun fixtureCover(name: String, tint: Int): String {
        val bitmap = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = RadialGradient(205f, 115f, 195f, intArrayOf(tint, 0xFF8A4467.toInt(), 0xFF222548.toInt()),
                null, Shader.TileMode.CLAMP)
            canvas.drawPaint(paint)
            paint.shader = null
            paint.color = 0xFF241E3D.toInt()
            for (i in 0..15) {
                val y = 206f + i * 7.5f
                canvas.drawRect(0f, y, 320f, y + 3f, paint)
            }
            paint.color = Color.WHITE
            paint.alpha = 184
            paint.strokeWidth = 2f
            paint.style = Paint.Style.STROKE
            canvas.drawCircle(203f, 111f, 52f, paint)
            return File(ctx.cacheDir, name).also { file ->
                file.outputStream().use { out -> Assert.assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) }
            }.absolutePath
        } finally { bitmap.recycle() }
    }

    private fun verify(style: DesignStyle, theme: ThemeMode, file: String, scale: Float = 1f) {
        render(style, theme, scale)
        compose.onNodeWithTag("simple-feature").assertIsDisplayed()
        assertPinnedLayout()
        compose.onNodeWithTag("simple-feature-action").assertIsDisplayed().assertHasClickAction()
        compose.onNodeWithText(tracks.first().first, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Late Night Radio", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("SoundCloud").assertDoesNotExist()
        compose.onNodeWithText(ctx.getString(R.string.music_source_telegram)).assertDoesNotExist()
        compose.onNodeWithTag("simple-home-favorites").assertIsDisplayed().performClick()
        Assert.assertEquals(listOf(MUSIC_FAVORITES_PLAYLIST_ID), favorites)
        compose.onNodeWithContentDescription(ctx.getString(R.string.music_settings_title)).assertIsDisplayed().performClick()
        Assert.assertEquals(1, settings.get())
        saveFrame(file)
        compose.onNodeWithTag("simple-home-find").performClick()
        compose.onNodeWithTag("simple-query").performTextInput("Radio")
        compose.onNodeWithText("Late Night Radio").assertExists()
        compose.onNodeWithText("Soft Focus").assertDoesNotExist()
        compose.onNodeWithText(ctx.getString(R.string.music_source_telegram)).assertDoesNotExist()
    }

    private fun render(style: DesignStyle, theme: ThemeMode, scale: Float,
        canResolve: Boolean = false, preview: AdvancedMusicPreviewHosts? = null) {
        // Any unintended TDLib lookup during entry fails immediately. One test simulates an unavailable message.
        val fake = Proxy.newProxyInstance(TelegramRepository::class.java.classLoader,
            arrayOf(TelegramRepository::class.java)) { self, method, args ->
            when (method.name.substringBefore('-')) {
                "hashCode" -> System.identityHashCode(self)
                "equals" -> self === args?.firstOrNull()
                "toString" -> "OfflineTelegramFixture"
                "observeChat" -> if (!canResolve) error("Unexpected chat lookup") else {
                    lookedUp += args?.firstOrNull() as Long
                    MutableStateFlow<ChatPreview?>(null)
                }
                "loadChat" -> if (!canResolve) error("Unexpected chat load") else Unit
                else -> error("Unexpected TDLib call: " + method.name)
            }
        } as TelegramRepository
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                val design = remember(style) { designFor(style, GlassQuality.Balanced, NavigationPlacement.Pinned) }
                BeyGramTheme(darkTheme = theme.isDark(false), tokens = tokensFor(ThemePreset.Warm, theme, false), design = design) {
                    val repository = remember(preview, fake) { if (preview == null) fake else UnavailableTelegramRepository() }
                    MyMusicScreen(if (preview == null) account else "offline-advanced-reference", repository, onBack = {},
                        onSearch = { error("Simple must not launch the Advanced source picker") },
                        onOpenPlaylist = { favorites += it }, onOpenSettings = { settings.incrementAndGet() },
                        previewProviderHosts = preview)
                }
            }
        }
    }

    private fun assertPinnedLayout() {
        val chrome = compose.onNodeWithTag("simple-home-top", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val stage = compose.onNodeWithTag("simple-feature", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val search = compose.onNodeWithTag("simple-home-find", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        Assert.assertTrue("The front of the stage must not sit behind the toolbar", stage.top + 1f >= chrome.bottom)
        Assert.assertTrue("Search is below the feature and never behind the toolbar", search.top + 1f >= stage.bottom)
        compose.onNodeWithContentDescription(ctx.getString(R.string.music_search_action)).assertDoesNotExist()
    }

    private fun saveFrame(file: String, requireLocalCoverPixels: Boolean = false) {
        compose.waitForIdle()
        // The real glass backdrop records a hardware layer. Give that layer a frame to show the decoded art,
        // and independently check the final pixels instead of equating a Compose node with a rendered image.
        repeat(if (requireLocalCoverPixels) 16 else 1) {
            Thread.sleep(180)
            val shot = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
            try {
                if (!requireLocalCoverPixels || warmCoverPixels(shot) >= 48) {
                    if (file == "simple-m2-light") assertNoHardArtEdge(shot)
                    File(ctx.cacheDir, "$file.png").outputStream().use { out ->
                        Assert.assertTrue(shot.compress(Bitmap.CompressFormat.PNG, 100, out))
                    }
                    return
                }
            } finally { shot.recycle() }
        }
        error("The decoded local cover did not reach actual screen pixels")
    }

    private fun assertNoHardArtEdge(bitmap: Bitmap) {
        val x = (bitmap.width * .44).toInt()
        var hardEdges = 0
        for (y in (bitmap.height * .145).toInt() until (bitmap.height * .271).toInt() step 5) {
            val left = bitmap.getPixel(x - 2, y)
            val right = bitmap.getPixel(x + 2, y)
            val maxDelta = maxOf(
                kotlin.math.abs(Color.red(left) - Color.red(right)),
                kotlin.math.abs(Color.green(left) - Color.green(right)),
                kotlin.math.abs(Color.blue(left) - Color.blue(right)),
            )
            if (maxDelta > 4) hardEdges++
        }
        Assert.assertEquals("Art should blend into the paper light theme with no vertical seam", 0, hardEdges)
    }

    private fun warmCoverPixels(bitmap: Bitmap): Int {
        var count = 0
        for (y in (bitmap.height * .18).toInt() until (bitmap.height * .27).toInt() step 5) {
            for (x in (bitmap.width * .79).toInt() until (bitmap.width * .96).toInt() step 5) {
                val p = bitmap.getPixel(x, y)
                if (Color.red(p) - Color.green(p) >= 18 && Color.red(p) - Color.blue(p) >= 30) count++
            }
        }
        return count
    }
}
