package com.beykus.beygram.ui.screens.music

import android.graphics.Bitmap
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
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = instrumentation.targetContext
    private val account = "offline-simple-route-fixture"
    private lateinit var previous: MusicHomeMode
    private var initialized = false
    private val settings = AtomicInteger()

    @Before fun seedFixture() {
        Assume.assumeTrue(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        previous = MusicHomeModeStore.read(ctx)
        MusicHomeModeStore.write(ctx, MusicHomeMode.Simple)
        initialized = true
        val repo = MusicLibraries.get(ctx)
        runBlocking {
            repo.setActiveAccount(account)
            listOf("Long Way Home" to "Mira Vale", "Late Night Radio" to "Juniper Club",
                "Soft Focus" to "Cloud Studies", "Coastal Line" to "Field Guides").forEachIndexed { index, (title, artist) ->
                repo.addTrack(MUSIC_FAVORITES_PLAYLIST_ID, PlaylistTrack(
                    "fixture-$index", title, artist, "", 130 + index,
                    PlaybackOrigin(-2026, index.toLong()+1, account), index.toLong(),
                ))
            }
        }
    }

    @After fun restore() {
        if (initialized) MusicHomeModeStore.write(ctx, previous)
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

    private fun verify(style: DesignStyle, theme: ThemeMode, file: String, scale: Float = 1f) {
        // Any unintended TDLib lookup during entry fails immediately rather than returning fake chat/media data.
        val fake = Proxy.newProxyInstance(TelegramRepository::class.java.classLoader,
            arrayOf(TelegramRepository::class.java)) { self, method, args ->
            when (method.name) {
                "hashCode" -> System.identityHashCode(self)
                "equals" -> self === args?.firstOrNull()
                "toString" -> "OfflineTelegramFixture"
                else -> error("Unexpected TDLib call on Simple entry: " + method.name)
            }
        } as TelegramRepository
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                val design = remember(style) { designFor(style, GlassQuality.Balanced, NavigationPlacement.Pinned) }
                BeyGramTheme(darkTheme = theme.isDark(false), tokens = tokensFor(ThemePreset.Warm, theme, false), design = design) {
                    MyMusicScreen(account, fake, onBack = {},
                        onSearch = { error("Simple must not launch the Advanced source picker") },
                        onOpenPlaylist = {}, onOpenSettings = { settings.incrementAndGet() })
                }
            }
        }
        compose.onNodeWithTag("simple-feature").assertIsDisplayed().assertHasClickAction()
        compose.onNodeWithText("Long Way Home", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("SoundCloud").assertDoesNotExist()
        compose.onNodeWithText(ctx.getString(R.string.music_source_telegram)).assertDoesNotExist()
        compose.onNodeWithContentDescription(ctx.getString(R.string.music_settings_title)).assertIsDisplayed().performClick()
        Assert.assertEquals(1, settings.get())
        compose.waitForIdle()
        val shot = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            File(ctx.cacheDir, "$file.png").outputStream().use { out ->
                Assert.assertTrue(shot.compress(Bitmap.CompressFormat.PNG, 100, out))
            }
        } finally { shot.recycle() }
        compose.onNodeWithContentDescription(ctx.getString(R.string.music_search_action)).performClick()
        compose.onNodeWithTag("simple-query").performTextInput("Radio")
        compose.onNodeWithText("Late Night Radio").assertExists()
        compose.onNodeWithText("Soft Focus").assertDoesNotExist()
        // The device is offline. Local matches appear before pressing any external submit button.
        compose.onNodeWithText(ctx.getString(R.string.music_source_telegram)).assertDoesNotExist()
    }
}
