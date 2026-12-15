package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import com.beykus.beygram.R
import com.beykus.beygram.domain.lyrics.LyricWord
import com.beykus.beygram.domain.lyrics.LyricsAttribution
import com.beykus.beygram.domain.lyrics.LyricsDocument
import com.beykus.beygram.domain.lyrics.LyricsLoadState
import com.beykus.beygram.domain.lyrics.LyricsSourceId
import com.beykus.beygram.domain.lyrics.LyricsSyncMode
import com.beykus.beygram.domain.lyrics.RichLyricLine
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.playback.PlaybackRepeatMode
import com.beykus.beygram.ui.screens.playback.KineticDirection
import com.beykus.beygram.ui.screens.playback.KineticDirectionPicker
import com.beykus.beygram.ui.screens.playback.KineticMotionOptions
import com.beykus.beygram.ui.screens.playback.LyricsContentV2
import com.beykus.beygram.ui.screens.playback.LyricsHeader
import com.beykus.beygram.ui.screens.playback.LyricsMotionStyle
import com.beykus.beygram.ui.screens.playback.LyricsStyleConfig
import com.beykus.beygram.ui.screens.playback.LyricsTransportBar
import com.beykus.beygram.ui.screens.playback.MusicPlayerUi
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.DarkTokens
import com.beykus.beygram.ui.theme.LightTokens
import com.beykus.beygram.ui.theme.toAmoled
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Production player chrome and lyrics router; no account, files, service, network or audio. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-rRU-w360dp-h780dp-xhdpi", application = Application::class)
class BgKineticDirectionScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test fun realPickerSelectsOneDirectionAtATime() {
        val mode = mutableStateOf(KineticDirection.Studio)
        lateinit var labels: List<String>
        compose.setContent {
            val context = LocalContext.current
            labels = listOf(R.string.kinetic_direction_studio, R.string.kinetic_direction_ink,
                R.string.kinetic_direction_pulse).map { context.getString(it) }
            BeyGramTheme(darkTheme = true) {
                Column { KineticDirectionPicker(mode.value) { mode.value = it } }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText(labels.first()).assertIsSelected()
        for (index in listOf(1, 2, 0)) {
            compose.onNodeWithText(labels[index]).performClick().assertIsSelected()
            labels.forEachIndexed { other, label ->
                if (other != index) compose.onNodeWithText(label).assertIsNotSelected()
            }
            compose.runOnIdle { check(mode.value == KineticDirection.entries[index]) }
        }
    }

    @Test fun exactWordsSeekAndTrackReplacementInTheSameSlot() {
        val timed = LyricsDocument(
            syncMode = LyricsSyncMode.WordSynced,
            lines = listOf(
                RichLyricLine(
                    1000, 3200, "Тихий свет реки",
                    words = listOf(
                        LyricWord(1000, 1630, 0, 5),
                        LyricWord(1630, 2500, 6, 10),
                        LyricWord(2500, 3200, 11, 15),
                    ),
                ),
                RichLyricLine(3300, 5100, "Плывёт за нами"),
            ),
            plainText = null,
            attribution = LyricsAttribution(LyricsSourceId.EmbeddedTags, "BG Kinetic • Demo"),
        )
        val position = mutableLongStateOf(2090)
        val mode = mutableStateOf(KineticDirection.Studio)
        val dark = mutableStateOf(true)
        val amoled = mutableStateOf(false)
        val camera = mutableStateOf(false)
        val large = mutableStateOf(false)
        val state = mutableStateOf<LyricsLoadState>(LyricsLoadState.Ready(timed))
        val track = mutableStateOf("kinetic-river")
        compose.setContent {
            val density = Density(LocalDensity.current.density, if (large.value) 1.65f else 1f)
            CompositionLocalProvider(LocalDensity provides density) {
                BeyGramTheme(
                    darkTheme = dark.value,
                    tokens = when {
                        !dark.value -> LightTokens
                        amoled.value -> DarkTokens.toAmoled()
                        else -> DarkTokens
                    },
                ) {
                    val motion = KineticMotionOptions(
                        direction = mode.value, style = LyricsMotionStyle.Smooth, reducedMotion = large.value,
                        followCamera = camera.value,
                    )
                    val player = MusicPlayerUi(
                        item = PlaybackItem(track.value, MediaKind.Audio, "", "Отражения", 60, performer = "BG Kinetic"),
                        playing = true, intentPlaying = true, buffering = false, failed = false,
                        ended = false, canNext = true, canPrevious = true, shuffleEnabled = false,
                        repeatMode = PlaybackRepeatMode.Off, speed = 1f, queueSize = 3, queueIndex = 1,
                    )
                    Surface(Modifier.fillMaxSize()) {
                        Column(Modifier.fillMaxSize()) {
                            LyricsHeader(player, null, { _, _, _ -> }, {}, {}, remember { FocusRequester() })
                            Box(Modifier.weight(1f)) {
                                LyricsContentV2(
                                    trackKey = track.value, accountId = "fixture",
                                    motion = motion, state = state.value, positionMs = position,
                                    playing = true, style = LyricsStyleConfig(
                                        kineticAvailable = true, kineticSelected = true, kinetic = motion,
                                    ),
                                    onSeekToMs = {}, onLongPressLine = {}, onEnableExternal = {}, onRetry = {},
                                )
                            }
                            LyricsTransportBar(player)
                        }
                    }
                }
            }
        }
        fun awaitPhrase(expected: String) {
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasTestTag("bg-kinetic-canvas") and hasText(expected))
                    .fetchSemanticsNodes().size == 1
            }
            compose.waitForIdle()
        }
        fun capture(name: String) {
            // Review-only frame sequence; do not generate or replace any golden on verify/record runs.
            if (System.getenv("VISUAL_LABEL") == "capture-screenshots") {
                compose.onRoot().captureRoboImage(filePath = "src/test/screenshots/kinetic_review_$name.png")
            }
        }
        for (direction in KineticDirection.entries) {
            compose.runOnIdle { mode.value = direction; position.longValue = 2090 }
            awaitPhrase("Тихий свет реки")
            if (direction == KineticDirection.Studio) {
                compose.onNode(hasTestTag("bg-kinetic-upcoming")).assertDoesNotExist()
            } else {
                compose.waitUntil(10_000) {
                    compose.onAllNodes(hasTestTag("bg-kinetic-upcoming")).fetchSemanticsNodes().size == 1
                }
            }
            capture(direction.name)
            if (System.getenv("VISUAL_LABEL") == "capture-screenshots") {
                for (frame in 0..24) {
                    compose.runOnIdle { position.longValue = 1210L + frame * 80L }
                    compose.waitForIdle()
                    capture(direction.name.lowercase() + "_" + frame.toString().padStart(2, '0'))
                }
            }
        }
        compose.runOnIdle { amoled.value = true; position.longValue = 2090 }
        awaitPhrase("Тихий свет реки")
        capture("amoled")
        compose.runOnIdle { position.longValue = 3650 }
        awaitPhrase("Плывёт за нами")
        capture("line")
        compose.onNode(hasTestTag("bg-kinetic-upcoming")).assertDoesNotExist()
        for (at in listOf(1400L, 3700L, 1200L, 4100L)) {
            compose.runOnIdle { position.longValue = at }
            awaitPhrase(if (at < 3200) "Тихий свет реки" else "Плывёт за нами")
        }
        compose.runOnIdle { position.longValue = 2090; mode.value = KineticDirection.Ink }
        awaitPhrase("Тихий свет реки")
        compose.runOnIdle {
            dark.value = false
            large.value = true
            position.longValue = 2090
            track.value = "kinetic-night"
            state.value = LyricsLoadState.Ready(timed.copy(
                lines = listOf(RichLyricLine(1000, 3200, "Новый день")),
                syncMode = LyricsSyncMode.LineSynced,
            ))
        }
        awaitPhrase("Новый день")
        compose.onNode(hasTestTag("bg-kinetic-upcoming")).assertDoesNotExist()
        capture("large")
        // Same Ink stack, same track and timestamps. Only a source word clock may move the
        // focus across the phrase. Keep the second line out of frame to isolate the camera.
        val first = timed.lines.first()
        for (exact in listOf(true, false)) {
            compose.runOnIdle {
                track.value = "kinetic-lake" // odd seed, first Ink composition is Stack
                large.value = false
                dark.value = true
                amoled.value = false
                camera.value = true
                position.longValue = 1310
                state.value = LyricsLoadState.Ready(timed.copy(
                    lines = listOf(if (exact) first else first.copy(words = emptyList())),
                    syncMode = if (exact) LyricsSyncMode.WordSynced else LyricsSyncMode.LineSynced,
                ))
            }
            val scope = if (exact) "words" else "line"
            awaitPhrase(first.text)
            capture("camera_" + scope + "_a")
            compose.runOnIdle { position.longValue = 2060 }
            awaitPhrase(first.text)
            capture("camera_" + scope + "_b")
            compose.runOnIdle { position.longValue = 2620 }
            awaitPhrase(first.text)
            capture("camera_" + scope + "_c")
        }
        compose.runOnIdle {
            camera.value = false
            state.value = LyricsLoadState.Ready(timed.copy(
                lines = listOf(RichLyricLine(1000, 3200, "שלום עולם")),
                syncMode = LyricsSyncMode.LineSynced,
            ))
        }
        awaitPhrase("שלום עולם")
        compose.onNode(hasTestTag("bg-kinetic-upcoming")).assertDoesNotExist()
        capture("rtl")
        compose.runOnIdle { state.value = LyricsLoadState.Loading }
        compose.waitForIdle()
        compose.onNode(hasTestTag("bg-kinetic-canvas")).assertDoesNotExist()
        compose.runOnIdle {
            state.value = LyricsLoadState.Ready(timed.copy(
                syncMode = LyricsSyncMode.Plain, plainText = "Без таймингов",
                lines = listOf(RichLyricLine(null, null, "Без таймингов")),
            ))
        }
        compose.waitForIdle()
        compose.onNode(hasTestTag("bg-kinetic-canvas")).assertDoesNotExist()
    }
}
