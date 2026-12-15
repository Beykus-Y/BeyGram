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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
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
import com.beykus.beygram.ui.screens.playback.KineticMotionOptions
import com.beykus.beygram.ui.screens.playback.LyricsContentV2
import com.beykus.beygram.ui.screens.playback.LyricsHeader
import com.beykus.beygram.ui.screens.playback.LyricsMotionStyle
import com.beykus.beygram.ui.screens.playback.LyricsStyleConfig
import com.beykus.beygram.ui.screens.playback.LyricsTransportBar
import com.beykus.beygram.ui.screens.playback.MusicPlayerUi
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Matching A/B runs through production Compose lyrics/chrome, no live playback or licensed content. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-rRU-w336dp-h780dp-xhdpi", application = Application::class)
class BgKineticCinemaScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test fun comparisonAndAccessibleFallbacks() {
        val lyrics = listOf(
            RichLyricLine(1_000, 2_650, "Город дышит", words = listOf(
                LyricWord(1_000, 1_680, 0, 5), LyricWord(1_680, 2_650, 6, 11),
            )),
            RichLyricLine(2_650, 4_425, "Вода несёт свет", words = listOf(
                LyricWord(2_650, 3_120, 0, 4), LyricWord(3_120, 3_740, 5, 10), LyricWord(3_740, 4_425, 11, 15),
            )),
            RichLyricLine(4_600, 6_560, "Снова тише", words = listOf(
                LyricWord(4_600, 5_350, 0, 5), LyricWord(5_350, 6_560, 6, 10),
            )),
            RichLyricLine(6_560, 8_920, "До самого утра", words = listOf(
                LyricWord(6_560, 7_000, 0, 2), LyricWord(7_000, 7_580, 3, 9), LyricWord(7_580, 8_920, 10, 14),
            )),
        )
        val timed = LyricsDocument(
            syncMode = LyricsSyncMode.WordSynced,
            lines = lyrics,
            plainText = null,
            attribution = LyricsAttribution(LyricsSourceId.EmbeddedTags, "BG Kinetic • Demo"),
        )
        val position = mutableLongStateOf(1_000)
        val cinematic = mutableStateOf(false)
        val reduced = mutableStateOf(false)
        val saver = mutableStateOf(false)
        val large = mutableStateOf(false)
        val document = mutableStateOf(timed)
        val trackKey = mutableStateOf("kinetic-blue-hour")
        compose.setContent {
            val density = Density(LocalDensity.current.density, if (large.value) 1.65f else 1f)
            CompositionLocalProvider(LocalDensity provides density) {
                BeyGramTheme(darkTheme = true) {
                    val motion = KineticMotionOptions(
                        direction = KineticDirection.Ink, followCamera = true,
                        cinemaCamera = cinematic.value, style = LyricsMotionStyle.Smooth,
                        reducedMotion = reduced.value, powerSaver = saver.value,
                    )
                    val player = MusicPlayerUi(
                        item = PlaybackItem("kinetic-blue-hour", MediaKind.Audio, "", "Синий час", 60, performer = "BG Kinetic"),
                        playing = true, intentPlaying = true, buffering = false, failed = false,
                        ended = false, canNext = true, canPrevious = true, shuffleEnabled = false,
                        repeatMode = PlaybackRepeatMode.Off, speed = 1f, queueSize = 3, queueIndex = 1,
                    )
                    Surface(Modifier.fillMaxSize()) {
                        Column(Modifier.fillMaxSize()) {
                            LyricsHeader(player, null, { _, _, _ -> }, {}, {}, remember { FocusRequester() })
                            Box(Modifier.weight(1f)) {
                                LyricsContentV2(
                                    trackKey = trackKey.value, accountId = "fixture",
                                    motion = motion, state = LyricsLoadState.Ready(document.value),
                                    positionMs = position, playing = true,
                                    style = LyricsStyleConfig(kineticAvailable = true, kineticSelected = true, kinetic = motion),
                                    onSeekToMs = {}, onLongPressLine = {}, onEnableExternal = {}, onRetry = {},
                                )
                            }
                            LyricsTransportBar(player)
                        }
                    }
                }
            }
        }
        fun waitForCurrent(text: String) {
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasTestTag("bg-kinetic-canvas") and hasText(text))
                    .fetchSemanticsNodes().size == 1
            }
            compose.waitForIdle()
        }
        fun assertCinema(enabled: Boolean) {
            val node = compose.onNode(hasTestTag("bg-kinetic-cinema"), useUnmergedTree = true)
            if (enabled) node.assertExists() else node.assertDoesNotExist()
        }
        val capture = System.getenv("VISUAL_LABEL") == "capture-screenshots"
        fun save(name: String) {
            if (capture) compose.onRoot().captureRoboImage(filePath = "src/test/screenshots/cinema_review_$name.png")
        }
        for (on in listOf(false, true)) {
            compose.runOnIdle { position.longValue = 1_000; cinematic.value = on }
            waitForCurrent(lyrics.first().text)
            assertCinema(on)
            val label = if (on) "depth" else "standard"
            if (capture) for (frame in 0..103) {
                val at = 1_000L + frame * 75L
                compose.runOnIdle { position.longValue = at }
                // During the gap the standard path may start an early transition, while 3D
                // waits for the boundary. Keep geometry matched; don't skip or pick frames.
                if (at !in 4_425L..4_599L) waitForCurrent(lyrics.last { it.startMs!! <= at }.text)
                else compose.waitForIdle()
                save(label + "_" + frame.toString().padStart(3, '0'))
            }
        }
        fun assertOutgoing(visible: Boolean) {
            val node = compose.onNode(hasTestTag("bg-kinetic-cinema-outgoing"), useUnmergedTree = true)
            if (visible) node.assertExists() else node.assertDoesNotExist()
        }
        for ((start, from, to) in listOf(
            Triple(2_650L, lyrics[0].text, lyrics[1].text),
            Triple(4_600L, lyrics[1].text, lyrics[2].text),
        )) {
            compose.runOnIdle { position.longValue = start - 65L }
            waitForCurrent(from)
            compose.runOnIdle { position.longValue = start + 35L }
            waitForCurrent(to)
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasTestTag("bg-kinetic-cinema-outgoing"), useUnmergedTree = true)
                    .fetchSemanticsNodes().size == 1
            }
            assertOutgoing(true)
            if (capture) for (frame in 0..28) {
                compose.runOnIdle { position.longValue = start + 35L + frame * 25L }
                compose.waitForIdle()
                save("exit_" + start + "_" + frame.toString().padStart(2, '0'))
            } else {
                compose.runOnIdle { position.longValue = start + 720L }
                compose.waitForIdle()
            }
            assertOutgoing(false)
        }
        // An adjacent jump can arrive within the cinematic window without being continuous.
        compose.runOnIdle { position.longValue = 1_100L }
        waitForCurrent(lyrics.first().text)
        compose.runOnIdle { position.longValue = 2_715L }
        waitForCurrent(lyrics[1].text)
        assertOutgoing(false)
        for (at in listOf(4_690L, 1_107L, 6_663L, 2_730L)) {
            compose.runOnIdle { position.longValue = at }
            waitForCurrent(lyrics.last { it.startMs!! <= at }.text)
        }
        compose.runOnIdle {
            trackKey.value = "local-hebrew"
            document.value = timed.copy(
                syncMode = LyricsSyncMode.LineSynced,
                lines = listOf(RichLyricLine(1_000, 2_650, "שלום עולם"), RichLyricLine(2_650, 4_425, "Новый кадр")),
            )
            position.longValue = 1_180
        }
        waitForCurrent("שלום עולם")
        assertCinema(true)
        save("rtl")
        compose.runOnIdle { position.longValue = 2_800 }
        waitForCurrent("Новый кадр")
        save("line")
        compose.runOnIdle { reduced.value = true }
        waitForCurrent("Новый кадр")
        assertCinema(false)
        save("reduced")
        compose.runOnIdle { reduced.value = false; saver.value = true }
        waitForCurrent("Новый кадр")
        assertCinema(false)
        save("saver")
        compose.runOnIdle { saver.value = false; large.value = true }
        waitForCurrent("Новый кадр")
        assertCinema(false)
        save("large")
    }
}
