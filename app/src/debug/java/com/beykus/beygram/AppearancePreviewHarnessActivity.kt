package com.beykus.beygram

import android.graphics.Color
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.beykus.beygram.data.music.provider.MusicProviderAccount
import com.beykus.beygram.data.music.provider.ProviderPlaylist
import com.beykus.beygram.data.music.provider.ProviderTrack
import com.beykus.beygram.ui.screens.music.AdvancedMusicPreviewHosts
import com.beykus.beygram.ui.screens.music.MusicHomeSource
import com.beykus.beygram.ui.screens.music.ProviderMusicHost
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.beykus.beygram.data.appearance.AppearanceSettingsStore
import kotlinx.coroutines.launch
import com.beykus.beygram.data.appearance.AppearanceConfig
import com.beykus.beygram.data.appearance.ChatWallpaper
import com.beykus.beygram.data.appearance.wallpaperPreset
import com.beykus.beygram.data.unavailable.UnavailableTelegramRepository
import com.beykus.beygram.ui.screens.music.MyMusicScreen
import com.beykus.beygram.ui.accessibility.LocalSystemReducedMotion
import com.beykus.beygram.ui.accessibility.rememberSystemReducedMotion
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.appearance.MessageAnimationConfig
import com.beykus.beygram.data.appearance.MessageAnimationDirection
import com.beykus.beygram.data.appearance.MessageAnimationPreset
import com.beykus.beygram.data.appearance.NavigationPlacement
import com.beykus.beygram.data.appearance.ThemeMode
import com.beykus.beygram.data.appearance.ThemePreset
import com.beykus.beygram.ui.screens.chat.LocalBubbleMetrics
import com.beykus.beygram.ui.screens.chat.bubbleMetricsFor
import com.beykus.beygram.ui.screens.theme.AppearancePage
import com.beykus.beygram.ui.screens.theme.ThemeSettingsScreen
import com.beykus.beygram.ui.design.rememberDesign
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.resolveTokens

/**
 * Debug-only visual harness for the Appearance redesign. It never signs in and never touches TDLib data.
 * Launch it with `adb shell am start -n com.beykus.beygram.dev/com.beykus.beygram.AppearancePreviewHarnessActivity`.
 */
class AppearancePreviewHarnessActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The same transparent bars the real Activity asks for. The default auto style draws the platform's light
        // navigation-bar scrim, which a translucent dock then shows as a band that does not exist in the app.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        val mode = ThemeMode.entries.firstOrNull { it.name == intent.getStringExtra("mode") } ?: ThemeMode.Dark
        val preset = ThemePreset.entries.firstOrNull { it.name == intent.getStringExtra("palette") } ?: ThemePreset.Warm
        val style = DesignStyle.entries.firstOrNull { it.name == intent.getStringExtra("style") } ?: DesignStyle.Default
        val quality = GlassQuality.entries.firstOrNull { it.name == intent.getStringExtra("quality") } ?: GlassQuality.Auto
        val placement = NavigationPlacement.entries.firstOrNull { it.name == intent.getStringExtra("placement") }
            ?: NavigationPlacement.Auto
        val initialPage = AppearancePage.entries.firstOrNull { it.name == intent.getStringExtra("page") } ?: AppearancePage.Overview
        // Debug-only: write the same appearance store the app reads, so a cold start can be tested with a saved style.
        if (intent.getBooleanExtra("persist", false)) {
            val persisted = AppearanceConfig(
                preset = preset,
                mode = mode,
                wallpaper = ChatWallpaper.Preset("lavender-flow", ChatWallpaper.DEFAULT_PATTERN_INTENSITY),
                messageAnimations = MessageAnimationConfig(
                    linkedDirections = true,
                    shared = MessageAnimationDirection(MessageAnimationPreset.Flow)
                ),
                designStyle = style,
                glassQuality = quality,
                navigationPlacement = placement
            )
            lifecycleScope.launch { AppearanceSettingsStore(applicationContext).save(persisted) }
        }
        // Scope visual QA input to this synthetic draft; never save intent-supplied wallpaper IDs.
        val previewId = intent.getStringExtra("wallpaper")?.let(::wallpaperPreset)?.id ?: "lavender-flow"
        setContent {
            val initial = remember {
                AppearanceConfig(
                    preset = preset,
                    mode = mode,
                    wallpaper = ChatWallpaper.Preset(previewId, ChatWallpaper.DEFAULT_PATTERN_INTENSITY),
                    messageAnimations = MessageAnimationConfig(
                        linkedDirections = true,
                        shared = MessageAnimationDirection(MessageAnimationPreset.Flow)
                    )
                )
            }
            val appearanceConfig = initial.copy(
                designStyle = style,
                glassQuality = quality,
                navigationPlacement = placement
            )
            var saved by remember { mutableStateOf(appearanceConfig) }
            var draft by remember { mutableStateOf(appearanceConfig) }
            val systemDark = isSystemInDarkTheme()
            val screen = remember { intent.getStringExtra("screen") }
            if (screen == "chrome") {
                DesignChromePreview(saved, systemDark)
                return@setContent
            }
            val design = rememberDesign(saved)
            BeyGramTheme(
                darkTheme = saved.mode.isDark(systemDark),
                tokens = resolveTokens(saved, systemDark),
                design = design,
                messageTextSizeSp = saved.messageTextSizeSp,
                messageLineSpacing = saved.messageLineSpacing
            ) {
                CompositionLocalProvider(
                    LocalSystemReducedMotion provides rememberSystemReducedMotion(),
                    LocalBubbleMetrics provides bubbleMetricsFor(
                        saved.bubbleStyle, saved.density, saved.bubbleCornerRadiusDp, design.bubbles
                    )
                ) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        if (screen == "music-advanced") {
                            // Exercise the actual Advanced entry without provider factories, accounts or transport.
                            val offlineHosts = remember {
                                AdvancedMusicPreviewHosts(
                                    yandex = OfflineMusicLayoutHost(R.string.yandex_tab_label),
                                    soundCloud = OfflineMusicLayoutHost(R.string.soundcloud_tab_label),
                                    initialSource = MusicHomeSource.entries.firstOrNull { it.name == intent.getStringExtra("musicSource") }
                                        ?: MusicHomeSource.Telegram,
                                )
                            }
                            MyMusicScreen(
                                accountId = "advanced-music-layout-fixture",
                                telegram = remember { UnavailableTelegramRepository() },
                                onBack = { finish() },
                                onSearch = { android.util.Log.i("BeyGramMusicProof", "search-source=${it.storageKey}") },
                                onOpenPlaylist = {},
                                previewProviderHosts = offlineHosts,
                            )
                        } else {
                            ThemeSettingsScreen(
                                saved = saved,
                                draft = draft,
                                onDraftChange = { draft = it },
                                onSave = { saved = it; draft = it },
                                onBack = { finish() },
                                initialPageName = initialPage.name,
                                // The harness shares the debug app's filesDir. Never let its synthetic preview delete
                                // a wallpaper imported by the real Dev build.
                                manageWallpaperFiles = false
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Exact localized labels; no provider state, content, account, playback, OAuth or network. */
private class OfflineMusicLayoutHost(@StringRes private val label: Int) : ProviderMusicHost {
    @Composable
    override fun tabLabel(): String = stringResource(label)

    @Composable
    override fun rememberLibraryAccount(): MusicProviderAccount? = null

    @Composable
    override fun isRefreshing(): Boolean = false

    override fun refresh() = Unit

    @Composable
    override fun SearchResults(
        query: String,
        onPlay: ((List<ProviderTrack>, Int) -> Unit)?,
        limit: Int?,
        onMore: (() -> Unit)?,
    ) = Unit

    override fun LazyListScope.libraryItems(
        account: MusicProviderAccount?,
        columns: Int,
        onPlay: ((List<ProviderTrack>, Int) -> Unit)?,
        onSignIn: () -> Unit,
        onOpenCollection: ((String) -> Unit)?,
        topInset: Dp,
    ) {
        item(key = "advanced-source-offline-$label") {
            Text(
                text = "${stringResource(label)} · Offline layout fixture",
                modifier = Modifier.padding(start = 16.dp, top = topInset + 24.dp, end = 16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }

    @Composable
    override fun CollectionScreen(ref: String, onBack: () -> Unit, onOpenCollection: (String) -> Unit) = Unit

    override fun albumRef(albumId: String): String = error("No albums in this fixture")
    override fun artistRef(artistId: String): String = error("No artists in this fixture")
    override fun playlistRef(playlist: ProviderPlaylist): String = error("No playlists in this fixture")
}
