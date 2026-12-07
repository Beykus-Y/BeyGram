package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.domain.lyrics.LyricsAnalysisBlockReason
import com.beykus.beygram.domain.lyrics.LyricsAudioUsePolicy
import com.beykus.beygram.domain.lyrics.LyricsExportBlockReason
import com.beykus.beygram.domain.lyrics.LyricsAnalysisBlockReason.LocalAudioUnavailable
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.screens.playback.LyricsNoTextWithPolicy
import com.beykus.beygram.ui.screens.playback.LyricsAudioDownloadStatus
import com.beykus.beygram.ui.screens.playback.LocalLyricsSetupPrompt
import com.beykus.beygram.ui.screens.playback.KineticSpeechActions
import com.beykus.beygram.ui.screens.playback.KineticSpeechControls
import com.beykus.beygram.ui.screens.playback.KineticSpeechUi
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.DarkTokens
import com.beykus.beygram.ui.theme.LightTokens
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Synthetic no-lyrics state: source policy blocks analysis while restricted catalog independently blocks export. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w320dp-h640dp-xhdpi", application = Application::class)
class LyricsSourcePolicyScreenshotTest(private val style: DesignStyle, private val dark: Boolean) {
    @get:Rule val compose = createComposeRule()

    @Test
    fun noTextStateShowsThePolicyBlockWithoutOfferingAnUnsafeAction() {
        val policy = LyricsAudioUsePolicy(
            analysisBlock = LyricsAnalysisBlockReason.ProviderPolicyUnconfirmed,
            exportBlock = LyricsExportBlockReason.RestrictedCatalog,
        )
        compose.setContent {
            BeyGramTheme(
                darkTheme = dark,
                tokens = if (dark) DarkTokens else LightTokens,
                design = designFor(style, GlassQuality.Balanced),
            ) {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize()) { LyricsNoTextWithPolicy(policy) }
                }
            }
        }
        compose.onNodeWithText("There are no lyrics for this track").assertExists()
        compose.onNodeWithText("Local transcription unavailable").assertExists()
        compose.onNodeWithText("Copying and exporting text are unavailable for restricted content.").assertExists()
        compose.onNodeWithTag("lyrics_local_policy_notice").assertExists()
        compose.onNodeWithText("Transcribe on device").assertDoesNotExist()
        captureReviewFrame()
    }

    @Test
    fun activeDownloadShowsWaitStateWithoutStartingAnotherDownload() {
        val policy = LyricsAudioUsePolicy(
            analysisBlock = LocalAudioUnavailable,
            exportBlock = null,
        )
        compose.setContent {
            BeyGramTheme(
                darkTheme = dark,
                tokens = if (dark) DarkTokens else LightTokens,
                design = designFor(style, GlassQuality.Balanced),
            ) {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize()) {
                        LyricsNoTextWithPolicy(
                            policy = policy,
                            audioDownload = LyricsAudioDownloadStatus(downloading = true, progressFraction = 0.4f),
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("Audio is downloading").assertExists()
        compose.onNodeWithText("Downloading · 40%").assertExists()
        compose.onNodeWithText("This is the current track's transfer. This screen does not start a separate download.").assertExists()
        compose.onNodeWithText("Transcribe on device").assertDoesNotExist()
        captureReviewFrame("download")
    }

    @Test
    fun setupActionRunsItsNavigationCallback() {
        var opened = 0
        compose.setContent {
            BeyGramTheme(
                darkTheme = dark,
                tokens = if (dark) DarkTokens else LightTokens,
                design = designFor(style, GlassQuality.Balanced),
            ) {
                Surface(Modifier.fillMaxSize()) {
                    LocalLyricsSetupPrompt(
                        title = com.beykus.beygram.R.string.bg_speech_disabled_for_lyrics,
                        detail = com.beykus.beygram.R.string.bg_speech_enable_for_lyrics,
                        onOpenSettings = { opened++ },
                    )
                }
            }
        }
        compose.onNodeWithText("BG Speech settings").performClick()
        assertEquals(1, opened)
    }

    @Test
    fun permittedNoTextTrackOffersAudioTranscription() {
        val actions = KineticSpeechActions(
            state = KineticSpeechUi(),
            label = com.beykus.beygram.R.string.bg_speech_lyrics_transcribe_audio,
            playing = false,
            start = {},
            hasOriginal = false,
            generateAnother = null,
        )
        compose.setContent {
            BeyGramTheme(
                darkTheme = dark,
                tokens = if (dark) DarkTokens else LightTokens,
                design = designFor(style, GlassQuality.Balanced),
            ) {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize()) {
                        KineticSpeechControls(actions)
                        LyricsNoTextWithPolicy(
                            policy = LyricsAudioUsePolicy(analysisBlock = null, exportBlock = LyricsExportBlockReason.RestrictedCatalog),
                            actions = actions,
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("There are no lyrics for this track").assertExists()
        compose.onNodeWithText("Transcribe audio").assertExists()
        compose.onNodeWithText("Local transcription unavailable").assertDoesNotExist()
        captureReviewFrame("allowed_yandex")
    }

    @Test
    fun permittedTranscriptionShowsProgressAndCancel() {
        val state = KineticSpeechUi().apply {
            running = true
            progress = 0.42f
        }
        val actions = KineticSpeechActions(
            state = state,
            label = com.beykus.beygram.R.string.bg_speech_lyrics_transcribe_audio,
            playing = false,
            start = {},
            hasOriginal = false,
            generateAnother = null,
        )
        compose.setContent {
            BeyGramTheme(
                darkTheme = dark,
                tokens = if (dark) DarkTokens else LightTokens,
                design = designFor(style, GlassQuality.Balanced),
            ) {
                Surface(Modifier.fillMaxSize()) {
                    KineticSpeechControls(actions)
                }
            }
        }
        compose.onNodeWithText("Cancel").assertExists()
        captureReviewFrame("transcribing")
    }

    @Test
    fun permittedTranscriptionFailureKeepsRetryAvailable() {
        val state = KineticSpeechUi().apply {
            status = com.beykus.beygram.R.string.bg_speech_lyrics_error
        }
        val actions = KineticSpeechActions(
            state = state,
            label = com.beykus.beygram.R.string.bg_speech_lyrics_transcribe_audio,
            playing = false,
            start = {},
            hasOriginal = false,
            generateAnother = null,
        )
        compose.setContent {
            BeyGramTheme(
                darkTheme = dark,
                tokens = if (dark) DarkTokens else LightTokens,
                design = designFor(style, GlassQuality.Balanced),
            ) {
                Surface(Modifier.fillMaxSize()) {
                    KineticSpeechControls(actions)
                }
            }
        }
        compose.onNodeWithText("Could not analyze the audio.").assertExists()
        compose.onNodeWithText("Transcribe audio").assertExists()
        captureReviewFrame("transcription_error")
    }

    @Test
    fun noTextWithSpeechActionKeepsExactlyOneToolbarControl() {
        val actions = KineticSpeechActions(
            state = KineticSpeechUi(),
            label = com.beykus.beygram.R.string.bg_speech_lyrics_generate,
            playing = false,
            start = {},
            hasOriginal = false,
            generateAnother = null,
        )
        compose.setContent {
            BeyGramTheme(
                darkTheme = dark,
                tokens = if (dark) DarkTokens else LightTokens,
                design = designFor(style, GlassQuality.Balanced),
            ) {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize()) {
                        // This is the LyricsPanel toolbar owner; the no-text content receives the same action state.
                        KineticSpeechControls(actions)
                        LyricsNoTextWithPolicy(
                            policy = LyricsAudioUsePolicy(analysisBlock = null, exportBlock = null),
                            actions = actions,
                        )
                    }
                }
            }
        }
        compose.onAllNodesWithTag("kinetic_speech_controls").assertCountEquals(1)
        captureReviewFrame("allowed_toolbar")
    }

    private fun captureReviewFrame(suffix: String = "restricted") {
        val path = "build/outputs/roborazzi/lyrics_source_policy_${style.name.lowercase()}_${if (dark) "dark" else "light"}_$suffix.png"
        if (System.getProperty("roborazzi.test.record") == "true" ||
            System.getProperty("roborazzi.test.compare") == "true"
        ) {
            compose.onRoot().captureRoboImage(path)
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun cases(): List<Array<Any>> = listOf(
            arrayOf(DesignStyle.Default, false),
            arrayOf(DesignStyle.LiquidGlass, true),
        )
    }
}
