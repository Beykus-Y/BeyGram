package com.beykus.beygram.ui.screenshots

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.appearance.NavigationPlacement
import com.beykus.beygram.data.music.provider.ProviderAlbum
import com.beykus.beygram.data.music.provider.ProviderPlaylist
import com.beykus.beygram.data.music.provider.ProviderTrack
import com.beykus.beygram.data.yandex.YandexCollectionItem
import com.beykus.beygram.data.yandex.YandexHistoryContextKind
import com.beykus.beygram.data.yandex.YandexHistoryDay
import com.beykus.beygram.data.yandex.YandexHistoryGroup
import com.beykus.beygram.data.yandex.YandexLandingBlock
import com.beykus.beygram.data.yandex.YandexLandingTab
import com.beykus.beygram.data.yandex.YandexLandingTabs
import com.beykus.beygram.data.yandex.YandexWheelItem
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.design.usesGlassPanels
import com.beykus.beygram.ui.screens.music.MusicCardColumn
import com.beykus.beygram.ui.screens.music.MusicCollectionActions
import com.beykus.beygram.ui.screens.music.MusicEditorialSectionHeader
import com.beykus.beygram.ui.screens.music.MusicSubscreenScaffold
import com.beykus.beygram.ui.screens.music.ProviderTrackRow
import com.beykus.beygram.ui.screens.music.yandex.LandingRow
import com.beykus.beygram.ui.screens.music.yandex.YandexArtistHeroHeader
import com.beykus.beygram.ui.screens.music.yandex.YandexHistoryContent
import com.beykus.beygram.ui.screens.music.yandex.YandexLandingContent
import com.beykus.beygram.ui.screens.music.yandex.YandexWheelContent
import com.beykus.beygram.ui.screens.music.yandex.landingRows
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
class MusicSubscreensCaptureTest {
    @get:Rule
    val compose = createComposeRule()

    private fun outFile(name: String): File {
        val dir = System.getenv("BEYGRAM_MUSIC_CAPTURE_DIR")
            ?.takeIf { it.isNotBlank() }
            ?: "build/visual-captures/music-subscreens"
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
    fun sub_01_wheel_liquid_glass_dark_ru() {
        compose.setContent { WheelCaptureScene(dark = true) }
        capture("01_wheel_liquid_glass_dark_ru.png")
    }

    @Test
    fun sub_02_wheel_liquid_glass_light_ru() {
        compose.setContent { WheelCaptureScene(dark = false) }
        capture("02_wheel_liquid_glass_light_ru.png")
    }

    @Test
    fun sub_03_landing_showcase_dark_ru() {
        compose.setContent { LandingCaptureScene(dark = true) }
        capture("03_landing_showcase_dark_ru.png")
    }

    @Test
    fun sub_04_landing_showcase_light_ru() {
        compose.setContent { LandingCaptureScene(dark = false) }
        capture("04_landing_showcase_light_ru.png")
    }

    @Test
    fun sub_05_history_timeline_dark_ru() {
        compose.setContent { HistoryCaptureScene(dark = true) }
        capture("05_history_timeline_dark_ru.png")
    }

    @Test
    fun sub_06_history_timeline_light_ru() {
        compose.setContent { HistoryCaptureScene(dark = false) }
        capture("06_history_timeline_light_ru.png")
    }

    @Test
    fun sub_07_wheel_font200_dark_ru() {
        compose.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 2.0f)) {
                WheelCaptureScene(dark = true)
            }
        }
        capture("07_wheel_font200_dark_ru.png")
    }

    @Test
    fun sub_08_artist_editorial_dark_ru() {
        compose.setContent { ArtistCaptureScene(dark = true) }
        capture("08_artist_editorial_dark_ru.png")
    }
}

@Composable
private fun rememberSubscreenCovers(): List<String> {
    val context = LocalContext.current
    return remember(context) {
        val dir = File(context.cacheDir, "music-subscreen-covers").apply { mkdirs() }
        val specs = listOf(
            intArrayOf(0xFF7C4DFFL.toInt(), 0xFF311042L.toInt()),
            intArrayOf(0xFF00B4D8L.toInt(), 0xFF03045EL.toInt()),
            intArrayOf(0xFFEC4899L.toInt(), 0xFF4C1D95L.toInt()),
            intArrayOf(0xFF10B981L.toInt(), 0xFF064E3BL.toInt()),
            intArrayOf(0xFFF59E0BL.toInt(), 0xFF7C2D12L.toInt()),
            intArrayOf(0xFFEA4C3BL.toInt(), 0xFF6B243FL.toInt()),
        )
        specs.mapIndexed { idx, colors ->
            val file = File(dir, "sub_cover_$idx.png")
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
private fun WheelCaptureScene(dark: Boolean) {
    val covers = rememberSubscreenCovers()
    val design = designFor(DesignStyle.LiquidGlass, GlassQuality.Balanced, NavigationPlacement.Pinned)
    BeyGramTheme(darkTheme = dark, design = design) {
        val cards = listOf(
            YandexWheelItem("WAVE", "w1", null, "Ночной синтвейв", "Неоновые ритмы и глубокий бас", listOf("mood:chill"), "cover://0", false, "#7C4DFF"),
            YandexWheelItem("WAVE", "w2", null, "Инди-утро", "Лёгкие гитары и свежие голоса", listOf("genre:indie"), "cover://1", false, "#00B4D8"),
            YandexWheelItem("WAVE", "w3", null, "Фокус и код", "Инструментальная электроника без слов", listOf("activity:work"), "cover://2", false, "#EC4899"),
            YandexWheelItem("WAVE", "w4", null, "Русский рок", "Классика и новые волны", listOf("genre:rusrock"), "cover://3", false, "#10B981"),
            YandexWheelItem("WAVE", "w5", null, "Тёплый джаз", "Виниловый саунд для вечера", listOf("genre:jazz"), "cover://4", false, "#F59E0B"),
            YandexWheelItem("WAVE", "w6", null, "Бодрый бег", "Высокий темп для тренировки", listOf("activity:run"), "cover://5", false, "#EA4C3B"),
        )
        YandexWheelContent(
            loading = false,
            failed = false,
            cards = cards,
            untitled = "Волна",
            onRetry = {},
            onLaunchWave = { _, _ -> },
            onBack = {},
            coverForUrl = { url -> url?.removePrefix("cover://")?.toIntOrNull()?.let { covers.getOrNull(it) } },
            bottomBar = {
                Box(Modifier.padding(bottom = if (design.usesGlassPanels) 10.dp else 0.dp)) {
                    NowPlayingBarHost(
                        mini = sampleSubMini(covers[0]),
                        keyboardVisible = false,
                        bottomInset = true,
                        floatingDock = design.usesGlassPanels,
                    )
                }
            },
            deterministicTimeSec = 1.4f,
        )
    }
}

@Composable
private fun LandingCaptureScene(dark: Boolean) {
    val covers = rememberSubscreenCovers()
    val design = designFor(DesignStyle.LiquidGlass, GlassQuality.Balanced, NavigationPlacement.Pinned)
    BeyGramTheme(darkTheme = dark, design = design) {
        val blocks = listOf(
            YandexLandingBlock("TABS", "tabs", null, null, null, YandexLandingTabs(0, listOf(
                YandexLandingTab("all", "Всё", emptyList()),
                YandexLandingTab("new", "Новинки", emptyList()),
                YandexLandingTab("charts", "Чарты", emptyList()),
                YandexLandingTab("moods", "Настроения", emptyList()),
            ))),
            YandexLandingBlock("NEW_RELEASES", "b1", "Новые релизы", "/landing/blocks/new"),
            YandexLandingBlock("CHART", "b2", "Чарт Яндекс Музыки", "/landing/blocks/chart"),
            YandexLandingBlock("MIXES", "b3", "Плейлисты дня", "/landing/blocks/mixes"),
            YandexLandingBlock("WAVES", "b4", "Потоки по жанрам", "/landing/blocks/waves"),
            YandexLandingBlock("EDITORIAL", "b5", "Выбор редакции", "/landing/blocks/editorial"),
            YandexLandingBlock("PODCASTS", "b6", "Ночной фокус", "/landing/blocks/focus"),
        )
        val rows: List<LandingRow> = landingRows(blocks, emptyMap(), "Подборка")
        val previews = mapOf(
            "b1" to listOf(
                YandexCollectionItem.Album(ProviderAlbum("a1", "Синтвейв", listOf("Neon Waves"), 2026, 12, "cover://0")),
                YandexCollectionItem.Album(ProviderAlbum("a2", "Ночной город", listOf("Северный Ветер"), 2026, 10, "cover://1")),
                YandexCollectionItem.Playlist(ProviderPlaylist("p1", "Плейлист дня", 40, "cover://2", false)),
                YandexCollectionItem.Artist("art1", "Ансамбль", "cover://3"),
            )
        )
        YandexLandingContent(
            title = "Главная",
            loading = false,
            failed = false,
            hasContent = true,
            rows = rows,
            previews = previews,
            diagnosticsError = null,
            onRetry = {},
            onDiagnostics = {},
            onOpenBlock = {},
            onSelectTab = { _, _ -> },
            onOpenPreviewItem = {},
            onBack = {},
            coverForUrl = { url -> url?.removePrefix("cover://")?.toIntOrNull()?.let { covers.getOrNull(it) } },
            bottomBar = {
                Box(Modifier.padding(bottom = if (design.usesGlassPanels) 10.dp else 0.dp)) {
                    NowPlayingBarHost(
                        mini = sampleSubMini(covers[0]),
                        keyboardVisible = false,
                        bottomInset = true,
                        floatingDock = design.usesGlassPanels,
                    )
                }
            },
            deterministicTimeSec = 1.2f,
        )
    }
}

@Composable
private fun HistoryCaptureScene(dark: Boolean) {
    val covers = rememberSubscreenCovers()
    val design = designFor(DesignStyle.LiquidGlass, GlassQuality.Balanced, NavigationPlacement.Pinned)
    BeyGramTheme(darkTheme = dark, design = design) {
        val days = listOf(
            YandexHistoryDay(
                date = "2026-12-02",
                groups = listOf(
                    YandexHistoryGroup(
                        kind = YandexHistoryContextKind.ALBUM,
                        target = "album:1",
                        title = "Ночной проспект",
                        subtitle = "Северный Ветер · 2026",
                        coverUrl = "cover://0",
                        tracks = listOf(
                            sampleSubTrack("t1", "Огни магистрали", "Северный Ветер", 214_000L, "cover://0"),
                            sampleSubTrack("t2", "Тихий причал", "Северный Ветер", 198_000L, "cover://0"),
                        ),
                    ),
                    YandexHistoryGroup(
                        kind = YandexHistoryContextKind.WAVE,
                        target = "user:onyourwave",
                        title = "Моя волна",
                        subtitle = "Концентрация",
                        coverUrl = null,
                        tracks = listOf(
                            sampleSubTrack("t3", "Стекло и неон", "Neon Waves", 242_000L, "cover://2"),
                        ),
                    ),
                ),
            ),
        )
        YandexHistoryContent(
            loading = false,
            failed = false,
            days = days,
            onRetry = {},
            onOpenGroup = {},
            onPlayTrack = { _, _ -> },
            onBack = {},
            coverForUrl = { url -> url?.removePrefix("cover://")?.toIntOrNull()?.let { covers.getOrNull(it) } },
            bottomBar = {
                Box(Modifier.padding(bottom = if (design.usesGlassPanels) 10.dp else 0.dp)) {
                    NowPlayingBarHost(
                        mini = sampleSubMini(covers[0]),
                        keyboardVisible = false,
                        bottomInset = true,
                        floatingDock = design.usesGlassPanels,
                    )
                }
            },
            deterministicTimeSec = 1.1f,
        )
    }
}

@Composable
private fun ArtistCaptureScene(dark: Boolean) {
    val covers = rememberSubscreenCovers()
    val design = designFor(DesignStyle.LiquidGlass, GlassQuality.Balanced, NavigationPlacement.Pinned)
    BeyGramTheme(darkTheme = dark, design = design) {
        val listState = rememberLazyListState()
        MusicSubscreenScaffold(
            title = "Северный Ветер",
            onBack = {},
            listState = listState,
            bottomBar = {
                Box(Modifier.padding(bottom = if (design.usesGlassPanels) 10.dp else 0.dp)) {
                    NowPlayingBarHost(
                        mini = sampleSubMini(covers[0]),
                        keyboardVisible = false,
                        bottomInset = true,
                        floatingDock = design.usesGlassPanels,
                    )
                }
            },
        ) { insets ->
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = insets.bottom + 24.dp),
            ) {
                item {
                    YandexArtistHeroHeader(
                        topInset = insets.top,
                        name = "Северный Ветер",
                        listeners = 1_482_900L,
                        coverPath = covers[0],
                        deterministicTimeSec = 1.5f,
                    )
                }
                item {
                    MusicCollectionActions(enabled = true, onPlay = {}, onShuffle = {})
                }
                item {
                    MusicEditorialSectionHeader(title = "Популярные треки", count = 3)
                    MusicCardColumn {
                        ProviderTrackRow(sampleSubTrack("1", "Ночной проспект", "Северный Ветер", 214_000L, covers[0]), onClick = {})
                        ProviderTrackRow(sampleSubTrack("2", "Огни магистрали", "Северный Ветер", 198_000L, covers[1]), onClick = {})
                        ProviderTrackRow(sampleSubTrack("3", "Свет витрин", "Северный Ветер", 226_000L, covers[2]), onClick = {})
                    }
                }
            }
        }
    }
}

private fun sampleSubMini(cover: String) = MiniPlayerUi(
    key = "mini-sub",
    title = "Ночной проспект",
    artist = "Северный Ветер",
    album = "Ночные огни",
    artworkPath = cover,
    audioPath = null,
    isMusic = true,
    playing = true,
    intentPlaying = true,
    buffering = false,
    failed = false,
    ended = false,
    canNext = true,
    durationSeconds = 214,
    origin = null,
    isVideoNote = false,
)

private fun sampleSubTrack(
    id: String,
    title: String,
    artist: String,
    durationMs: Long,
    coverUrl: String?,
) = ProviderTrack(
    trackId = id,
    title = title,
    artists = listOf(artist),
    albumTitle = "Ночной проспект",
    durationMs = durationMs,
    coverUrl = coverUrl,
    isAvailable = true,
    liked = true,
)
