package com.beykus.beygram.playback

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.appearance.NavigationPlacement
import com.beykus.beygram.data.appearance.ThemeMode
import com.beykus.beygram.data.appearance.ThemePreset
import com.beykus.beygram.data.music.provider.MusicProviderFailure
import com.beykus.beygram.data.music.provider.ProviderPlaylist
import com.beykus.beygram.data.music.provider.ProviderSource
import com.beykus.beygram.data.music.provider.ProviderTrack
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.screens.music.MusicHomeSource
import com.beykus.beygram.ui.screens.music.MyMusicShell
import com.beykus.beygram.ui.screens.music.soundcloud.SoundCloudShelf
import com.beykus.beygram.ui.screens.music.soundcloud.soundCloudHomeItems
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.tokensFor
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Production catalog and source selector rendered on Android with local, non-personal data only. */
@RunWith(AndroidJUnit4::class)
class SoundCloudCatalogNativeUiTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val tracks = listOf(
        track("1", "After the Rain", "Fixture Artist"),
        track("2", "City Lights", "Fixture Duo"),
        track("3", "Slow Motion", "Fixture Ensemble"),
    )
    private val playlists = listOf(
        ProviderPlaylist("fixture-1", "Late Night", 12, null, false, null, "Fixture curators", null),
        ProviderPlaylist("fixture-2", "Soft Focus", 8, null, false, null, "Fixture curators", null),
    )

    @Test fun material2Catalog() = renderAndCapture(DesignStyle.Material2, ThemeMode.Light, "soundcloud-m2")
    @Test fun material3Catalog() = renderAndCapture(DesignStyle.Material3, ThemeMode.Dark, "soundcloud-m3")
    @Test fun liquidGlassAmoledCatalog() = renderAndCapture(DesignStyle.LiquidGlass, ThemeMode.Amoled, "soundcloud-glass")

    @Test fun scaledSourcePickerRemainsUsableInAllThreeTabs() {
        setCatalog(DesignStyle.LiquidGlass, ThemeMode.Amoled, fontScale = 2f)
        val soundCloud = compose.onNode(hasText("SoundCloud") and hasClickAction())
        val telegram = compose.onNode(hasText(context.getString(R.string.music_source_telegram)) and hasClickAction())
        val yandex = compose.onNode(hasText("Yandex") and hasClickAction())
        soundCloud.assertIsDisplayed().assertIsSelected()
        telegram.assertIsDisplayed().performClick()
        telegram.assertIsSelected()
        yandex.assertIsDisplayed().performClick()
        yandex.assertIsSelected()
        soundCloud.performClick().assertIsSelected()
        saveFullScreen("soundcloud-glass-scale2")
    }

    @Test fun partialErrorKeepsTheOtherShelfUsableAndOffersRetry() {
        compose.setContent {
            BeyGramTheme {
                var trending by remember {
                    mutableStateOf(SoundCloudShelf<ProviderTrack>(failure = MusicProviderFailure.Network))
                }
                Column(Modifier.fillMaxSize()) {
                    LazyColumn {
                        soundCloudHomeItems(
                            tracks = trending, playlists = SoundCloudShelf(data = playlists), columns = 2,
                            onPlay = { _, _ -> }, onOpenPlaylist = {},
                            retryTracks = { trending = SoundCloudShelf(data = tracks) },
                            retryPlaylists = {}, topInset = 0.dp,
                        )
                    }
                }
            }
        }
        compose.onNodeWithText(context.getString(R.string.soundcloud_playback_network)).assertIsDisplayed()
        compose.onNodeWithText("Late Night").assertIsDisplayed()
        saveFullScreen("soundcloud-partial-error")
        compose.onNodeWithText(context.getString(R.string.yandex_library_retry)).performClick()
        compose.onNodeWithText("After the Rain").assertIsDisplayed()
    }

    private fun renderAndCapture(style: DesignStyle, mode: ThemeMode, name: String) {
        setCatalog(style, mode, fontScale = 1f)
        compose.onNode(hasText("SoundCloud") and hasClickAction()).assertIsDisplayed().assertIsSelected()
        compose.onNodeWithText("After the Rain").assertIsDisplayed()
        saveFullScreen(name)
    }

    private fun setCatalog(style: DesignStyle, mode: ThemeMode, fontScale: Float) {
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                val design = remember(style) { designFor(style, GlassQuality.Balanced, NavigationPlacement.Pinned) }
                BeyGramTheme(
                    darkTheme = mode.isDark(false),
                    tokens = tokensFor(ThemePreset.Warm, mode, false),
                    design = design,
                ) {
                    var selected by remember { mutableStateOf(MusicHomeSource.SoundCloud) }
                    MyMusicShell(
                        showSourceSwitch = true, selectedSource = selected,
                        providerLabel = "Yandex", onSelectSource = { selected = it },
                        soundCloudLabel = "SoundCloud", showSoundCloud = true,
                        onBack = {}, onSearch = {}, onSettings = {},
                    ) { insets, columns ->
                        if (selected == MusicHomeSource.SoundCloud) {
                            soundCloudHomeItems(
                                tracks = SoundCloudShelf(data = tracks),
                                playlists = SoundCloudShelf(data = playlists),
                                columns = columns,
                                onPlay = { _, _ -> }, onOpenPlaylist = {},
                                retryTracks = {}, retryPlaylists = {}, topInset = insets.top,
                            )
                        } else item { Text(selected.name) }
                    }
                }
            }
        }
    }

    private fun saveFullScreen(name: String) {
        compose.waitForIdle()
        val screenshot = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        val path = File(context.cacheDir, "$name.png")
        path.outputStream().use { assertTrue(screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    private fun track(id: String, title: String, artist: String) = ProviderTrack(
        trackId = id, title = title, artists = listOf(artist), albumTitle = null,
        durationMs = 183_000, coverUrl = null, isAvailable = true, source = ProviderSource.SoundCloud,
    )
}
