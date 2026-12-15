package com.beykus.beygram.ui.screenshots

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.appearance.NavigationPlacement
import com.beykus.beygram.data.music.MusicPlaylist
import com.beykus.beygram.data.music.PlaylistTrack
import com.beykus.beygram.data.music.provider.ProviderAlbum
import com.beykus.beygram.data.music.provider.ProviderPlaylist
import com.beykus.beygram.data.music.provider.ProviderTrack
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.design.LocalDesignSystem
import com.beykus.beygram.ui.design.LocalGlassBackdrop
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.design.glassBackdropSource
import com.beykus.beygram.ui.design.glassScreenBackground
import com.beykus.beygram.ui.design.recordsGlassBackdrop
import com.beykus.beygram.ui.design.rememberGlassBackdrop
import com.beykus.beygram.ui.design.usesGlassPanels
import com.beykus.beygram.ui.screens.music.MusicCardColumn
import com.beykus.beygram.ui.screens.music.MusicCollectionActions
import com.beykus.beygram.ui.screens.music.MusicCollectionHeader
import com.beykus.beygram.ui.screens.music.MusicCollectionKind
import com.beykus.beygram.ui.screens.music.MusicCollectionTopBar
import com.beykus.beygram.ui.screens.music.MusicHomeSource
import com.beykus.beygram.ui.screens.music.MusicLoadingSkeleton
import com.beykus.beygram.ui.screens.music.MusicPlaylistCoverFill
import com.beykus.beygram.ui.screens.music.MusicScreenGutter
import com.beykus.beygram.ui.screens.music.MusicTrackRow
import com.beykus.beygram.ui.screens.music.MyMusicShell
import com.beykus.beygram.ui.screens.music.currentAcousticRendererKind
import com.beykus.beygram.ui.screens.music.musicCard
import com.beykus.beygram.ui.screens.music.telegramMusicItems
import com.beykus.beygram.ui.screens.music.yandex.YandexActionRail
import com.beykus.beygram.ui.screens.music.yandex.YandexWaveHeroStage
import com.beykus.beygram.ui.screens.music.yandex.yandexLibraryContentItems
import com.beykus.beygram.ui.screens.playback.MiniPlayerUi
import com.beykus.beygram.ui.screens.playback.NowPlayingBarHost
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-w360dp-h780dp-xhdpi", application = Application::class)
class MusicRedesignCaptureTest {
    @get:Rule
    val compose = createComposeRule()

    private fun outFile(name: String): File {
        val dir = System.getenv("BEYGRAM_MUSIC_CAPTURE_DIR")
            ?.takeIf { it.isNotBlank() }
            ?: "build/visual-captures/music-redesign"
        return File(dir, name).also { it.parentFile?.mkdirs() }
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val shouldCapture = !System.getenv("BEYGRAM_MUSIC_CAPTURE_DIR").isNullOrBlank() ||
            java.lang.Boolean.getBoolean("roborazzi.test.record") ||
            java.lang.Boolean.getBoolean("roborazzi.test.compare")
        if (shouldCapture) {
            compose.onRoot().captureRoboImage(outFile(name))
        }
    }

    @Test
    fun after_01_yandex_active_liquid_glass_dark_ru() {
        println("MusicAcousticRendererKind=${currentAcousticRendererKind()}")
        compose.setContent {
            YandexCaptureScene(
                style = DesignStyle.LiquidGlass,
                dark = true,
                active = true,
                playing = true,
                mini = sampleMini(playing = true),
            )
        }
        capture("01_yandex_active_liquid_glass_dark_ru.png")
    }

    @Test
    fun after_02_yandex_idle_liquid_glass_light_ru() {
        compose.setContent {
            YandexCaptureScene(
                style = DesignStyle.LiquidGlass,
                dark = false,
                active = false,
                playing = false,
                mini = sampleMini(playing = false),
            )
        }
        capture("02_yandex_idle_liquid_glass_light_ru.png")
    }

    @Test
    fun after_03_telegram_filled_default_dark_ru() {
        compose.setContent {
            TelegramCaptureScene(
                style = DesignStyle.Default,
                dark = true,
                empty = false,
                mini = sampleMini(playing = true),
            )
        }
        capture("03_telegram_filled_default_dark_ru.png")
    }

    @Test
    fun after_04_telegram_empty_material3_light_ru() {
        compose.setContent {
            TelegramCaptureScene(
                style = DesignStyle.Material3,
                dark = false,
                empty = true,
                mini = null,
            )
        }
        capture("04_telegram_empty_material3_light_ru.png")
    }

    @Test
    fun after_05_yandex_loading_error_signature_dark_ru() {
        compose.setContent {
            YandexLoadingErrorScene(style = DesignStyle.Signature, dark = true)
        }
        capture("05_yandex_loading_error_signature_dark_ru.png")
    }

    @Test
    fun after_06_yandex_scrolled_material2_dark_ru() {
        compose.setContent {
            YandexCaptureScene(
                style = DesignStyle.Material2,
                dark = true,
                active = true,
                playing = true,
                initialScrollIndex = 2,
                mini = sampleMini(playing = true),
            )
        }
        capture("06_yandex_scrolled_material2_dark_ru.png")
    }

    @Test
    fun after_07_yandex_font200_liquid_glass_dark_ru() {
        compose.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 2.0f)) {
                YandexCaptureScene(
                    style = DesignStyle.LiquidGlass,
                    dark = true,
                    active = true,
                    playing = true,
                    mini = sampleMini(playing = true),
                )
            }
        }
        capture("07_yandex_font200_liquid_glass_dark_ru.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "ru-w320dp-h640dp-xhdpi", application = Application::class)
    fun after_08_yandex_small_320dp_dark_ru() {
        compose.setContent {
            YandexCaptureScene(
                style = DesignStyle.LiquidGlass,
                dark = true,
                active = true,
                playing = true,
                mini = sampleMini(playing = true),
            )
        }
        capture("08_yandex_small_320dp_dark_ru.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "ru-w840dp-h720dp-xhdpi", application = Application::class)
    fun after_09_yandex_large_840dp_dark_ru() {
        compose.setContent {
            YandexCaptureScene(
                style = DesignStyle.LiquidGlass,
                dark = true,
                active = true,
                playing = true,
                mini = sampleMini(playing = true),
            )
        }
        capture("09_yandex_large_840dp_dark_ru.png")
    }

    @Test
    fun after_10_collection_detail_liquid_glass_dark_ru() {
        compose.setContent {
            CollectionDetailCaptureScene(style = DesignStyle.LiquidGlass, dark = true)
        }
        capture("10_collection_detail_liquid_glass_dark_ru.png")
    }
}

@Composable
private fun rememberSyntheticCovers(): List<String> {
    val context = LocalContext.current
    return remember(context) {
        val dir = File(context.cacheDir, "music-capture-covers").apply { mkdirs() }
        val specs = listOf(
            intArrayOf(0xFFEA4C3BL.toInt(), 0xFF6B243FL.toInt()),
            intArrayOf(0xFF00A8E8L.toInt(), 0xFF0A2E5CL.toInt()),
            intArrayOf(0xFF10B981L.toInt(), 0xFF064E3BL.toInt()),
            intArrayOf(0xFFF59E0BL.toInt(), 0xFF7C2D12L.toInt()),
            intArrayOf(0xFF8B5CF6L.toInt(), 0xFF311042L.toInt()),
            intArrayOf(0xFFEC4899L.toInt(), 0xFF4C1D95L.toInt()),
        )
        specs.mapIndexed { idx, colors ->
            val file = File(dir, "cover_$idx.png")
            if (!file.exists()) {
                val bmp = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(0f, 0f, 160f, 160f, colors[0], colors[1], Shader.TileMode.CLAMP)
                }
                canvas.drawRect(0f, 0f, 160f, 160f, paint)
                val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0x44FFFFFF
                    style = Paint.Style.STROKE
                    strokeWidth = 4f
                }
                canvas.drawCircle(80f, 80f, 44f, ringPaint)
                canvas.drawCircle(80f, 80f, 18f, ringPaint)
                FileOutputStream(file).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 90, out) }
            }
            file.absolutePath
        }
    }
}

@Composable
private fun YandexCaptureScene(
    style: DesignStyle,
    dark: Boolean,
    active: Boolean,
    playing: Boolean,
    mini: MiniPlayerUi?,
    initialScrollIndex: Int = 0,
) {
    val covers = rememberSyntheticCovers()
    val design = designFor(style, GlassQuality.Balanced, NavigationPlacement.Pinned)
    BeyGramTheme(darkTheme = dark, design = design) {
        val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialScrollIndex)
        MyMusicShell(
            showSourceSwitch = true,
            selectedSource = MusicHomeSource.Provider,
            providerLabel = "Яндекс",
            onSelectSource = {},
            onBack = {},
            onSearch = {},
            onSettings = {},
            listState = listState,
            bottomBar = if (mini != null) ({
                Box(Modifier.padding(bottom = if (design.usesGlassPanels) 10.dp else 0.dp)) {
                    NowPlayingBarHost(
                        mini = mini.copy(artworkPath = covers[0]),
                        keyboardVisible = false,
                        bottomInset = true,
                        floatingDock = design.usesGlassPanels,
                    )
                }
            }) else null,
        ) { insets, _ ->
            item(key = "yandex-wave") {
                YandexWaveHeroStage(
                    topInset = insets.top,
                    starting = false,
                    active = active,
                    playing = playing,
                    subtitle = if (active) "Концентрация · Сейчас играет «Ночной проспект»" else "Концентрация · Русский",
                    onPrimaryAction = {},
                    onSettings = {},
                    deterministicTimeSec = 1.6f,
                )
            }
            item(key = "yandex-action-rail-dev") {
                YandexActionRail(onOpenLanding = {}, onOpenWheel = {}, onOpenHistory = {})
            }
            yandexLibraryContentItems(
                likedCount = 921,
                playlists = listOf(
                    ProviderPlaylist(kind = "101", title = "16.08", trackCount = 40, coverUrl = "cover://0", isOwn = true, ownerUid = "1"),
                    ProviderPlaylist(kind = "102", title = "В дорогу", trackCount = 12, coverUrl = "cover://1", isOwn = true, ownerUid = "1"),
                    ProviderPlaylist(kind = "103", title = "Ночной драйв", trackCount = 24, coverUrl = "cover://2", isOwn = true, ownerUid = "1"),
                    ProviderPlaylist(kind = "104", title = "Утро и кофе", trackCount = 15, coverUrl = "cover://4", isOwn = true, ownerUid = "1"),
                ),
                albums = listOf(
                    ProviderAlbum("a1", "Синтвейв", listOf("Neon Waves"), 2026, 12, "cover://4"),
                    ProviderAlbum("a2", "Мой 2025", listOf("Итоги года"), 2025, 50, "cover://3"),
                    ProviderAlbum("a3", "В дорогу", listOf("Инди-сборник"), 2024, 18, "cover://1"),
                    ProviderAlbum("a4", "Полночь", listOf("Северный Ветер"), 2025, 10, "cover://5"),
                ),
                likedPreview = listOf(
                    sampleProviderTrack("t1", "Ночной проспект", "Северный Ветер", 214_000L, "cover://0"),
                    sampleProviderTrack("t2", "Очень длинное название трека, которое красиво сокращается", "Исполнитель", 187_000L, "cover://1"),
                    sampleProviderTrack("t3", "Свет витрин", "Луна и Море", 198_000L, "cover://2"),
                ),
                showFilterToggle = true,
                filterOpen = false,
                filterQuery = "",
                onToggleFilter = {},
                onFilterQueryChange = {},
                canCreatePlaylist = true,
                onCreatePlaylist = {},
                onOpenLiked = {},
                onPlayLiked = {},
                onOpenPlaylist = {},
                onOpenAlbum = {},
                onPlayLikedPreview = { _, _ -> },
                onShowAllLiked = {},
                coverForUrl = { url ->
                    val idx = url?.removePrefix("cover://")?.toIntOrNull()
                    if (idx != null) covers.getOrNull(idx) else null
                },
            )
        }
    }
}

@Composable
private fun TelegramCaptureScene(
    style: DesignStyle,
    dark: Boolean,
    empty: Boolean,
    mini: MiniPlayerUi?,
) {
    val covers = rememberSyntheticCovers()
    val design = designFor(style, GlassQuality.Balanced, NavigationPlacement.Pinned)
    BeyGramTheme(darkTheme = dark, design = design) {
        val favorites = if (empty) emptyList() else listOf(
            samplePlaylistTrack("1", "Ночной город", "Северный ветер", 214),
            samplePlaylistTrack("2", "Очень длинное название трека в библиотеке", "Исполнитель", 187),
            samplePlaylistTrack("3", "Утро", "Ансамбль", 252),
        )
        val playlists = if (empty) emptyList() else listOf(
            MusicPlaylist(id = "p1", title = "16.08", description = "", coverPath = covers[0], tracks = favorites),
            MusicPlaylist(id = "p2", title = "В дорогу", description = "", coverPath = covers[1], tracks = favorites.take(2)),
            MusicPlaylist(id = "p3", title = "Ночной драйв", description = "", coverPath = covers[2], tracks = favorites),
        )
        MyMusicShell(
            showSourceSwitch = true,
            selectedSource = MusicHomeSource.Telegram,
            providerLabel = "Яндекс",
            onSelectSource = {},
            onBack = {},
            onSearch = {},
            onSettings = {},
            bottomBar = if (mini != null) ({
                Box(Modifier.padding(bottom = if (design.usesGlassPanels) 10.dp else 0.dp)) {
                    NowPlayingBarHost(
                        mini = mini.copy(artworkPath = covers[0]),
                        keyboardVisible = false,
                        bottomInset = true,
                        floatingDock = design.usesGlassPanels,
                    )
                }
            }) else null,
        ) { insets, _ ->
            telegramMusicItems(
                topInset = insets.top,
                loading = false,
                storageError = false,
                favorites = favorites,
                recent = favorites,
                downloadedCount = if (empty) 0 else 7,
                smartCollections = if (empty) emptyList() else listOf(
                    MusicCollectionKind.Frequent to 12,
                    MusicCollectionKind.Added to 9,
                ),
                playlists = playlists,
                coverForTrack = { track ->
                    when (track.itemId) {
                        "1" -> covers[0]
                        "2" -> covers[1]
                        else -> covers[2]
                    }
                },
                onShuffleAll = if (empty) null else ({}),
                onCreatePlaylist = {},
                onOpenPlaylist = {},
                onPlayRecent = {},
            )
        }
    }
}

@Composable
private fun YandexLoadingErrorScene(style: DesignStyle, dark: Boolean) {
    val design = designFor(style, GlassQuality.Balanced, NavigationPlacement.Pinned)
    BeyGramTheme(darkTheme = dark, design = design) {
        val palette = beyGramPalette()
        MyMusicShell(
            showSourceSwitch = true,
            selectedSource = MusicHomeSource.Provider,
            providerLabel = "Яндекс",
            onSelectSource = {},
            onBack = {},
            onSearch = {},
            onSettings = {},
        ) { insets, _ ->
            item {
                Spacer(Modifier.height(insets.top + 8.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = MusicScreenGutter, vertical = 6.dp)
                        .musicCard()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.ErrorOutline, null, tint = palette.danger, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(12.dp))
                    Text("Не удалось загрузить библиотеку", color = palette.textPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    FilledTonalButton(onClick = {}) { Text("Повторить") }
                }
            }
            item { MusicLoadingSkeleton() }
        }
    }
}

@Composable
private fun CollectionDetailCaptureScene(style: DesignStyle, dark: Boolean) {
    val covers = rememberSyntheticCovers()
    val design = designFor(style, GlassQuality.Balanced, NavigationPlacement.Pinned)
    BeyGramTheme(darkTheme = dark, design = design) {
        val palette = beyGramPalette()
        val glassBackdrop = if (design.recordsGlassBackdrop) rememberGlassBackdrop() else null
        Box(Modifier.fillMaxSize()) {
            Scaffold(
                modifier = Modifier
                    .glassScreenBackground(design, palette.screen)
                    .then(if (glassBackdrop != null) Modifier.glassBackdropSource(glassBackdrop) else Modifier),
                containerColor = Color.Transparent,
                topBar = { MusicCollectionTopBar(title = "16.08", onBack = {}) },
            ) { padding ->
                LazyColumn(
                    Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(bottom = 96.dp),
                ) {
                    item {
                        MusicCollectionHeader(
                            title = "16.08 — Ночной эфир",
                            subtitle = "Подборка для поздних поездок и фокуса",
                            summary = "40 треков · 2 ч 18 мин",
                        ) { mod ->
                            MusicPlaylistCoverFill(coverPath = covers[0], modifier = mod)
                        }
                    }
                    item {
                        MusicCollectionActions(enabled = true, onPlay = {}, onShuffle = {})
                    }
                    item {
                        MusicCardColumn {
                            MusicTrackRow(samplePlaylistTrack("1", "Ночной город", "Северный ветер", 214), false, {}, coverPath = covers[0])
                            MusicTrackRow(samplePlaylistTrack("2", "Свет витрин", "Луна и Море", 198), false, {}, coverPath = covers[1])
                            MusicTrackRow(samplePlaylistTrack("3", "Полночь на проспекте", "Neon Waves", 246), false, {}, coverPath = covers[4])
                            MusicTrackRow(samplePlaylistTrack("4", "Тёплый винил", "Ансамбль", 183), false, {}, coverPath = covers[3])
                        }
                    }
                }
            }
            CompositionLocalProvider(LocalGlassBackdrop provides glassBackdrop) {
                Box(Modifier.align(Alignment.BottomCenter).padding(bottom = if (design.usesGlassPanels) 10.dp else 0.dp)) {
                    NowPlayingBarHost(
                        mini = sampleMini(playing = true).copy(artworkPath = covers[0]),
                        keyboardVisible = false,
                        bottomInset = true,
                        floatingDock = design.usesGlassPanels,
                    )
                }
            }
        }
    }
}

private fun sampleMini(playing: Boolean) = MiniPlayerUi(
    key = "mini-1",
    title = "Ночной проспект",
    artist = "Северный Ветер",
    album = "Ночные огни",
    artworkPath = null,
    audioPath = null,
    isMusic = true,
    playing = playing,
    intentPlaying = playing,
    buffering = false,
    failed = false,
    ended = false,
    canNext = true,
    durationSeconds = 214,
    origin = null,
    isVideoNote = false,
)

private fun samplePlaylistTrack(id: String, title: String, performer: String, sec: Int) = PlaylistTrack(
    itemId = id,
    title = title,
    performer = performer,
    album = "",
    durationSeconds = sec,
    origin = null,
    addedAt = 0L,
)

private fun sampleProviderTrack(
    id: String,
    title: String,
    performer: String,
    durationMs: Long,
    coverUrl: String,
) = ProviderTrack(
    trackId = id,
    title = title,
    artists = listOf(performer),
    albumTitle = "Синтвейв",
    durationMs = durationMs,
    coverUrl = coverUrl,
    isAvailable = true,
    liked = true,
)
