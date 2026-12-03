package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.appearance.NavigationPlacement
import com.beykus.beygram.data.speech.SpeechLanguage
import com.beykus.beygram.data.speech.SpeechSettings
import com.beykus.beygram.data.speech.SpeechTranscript
import com.beykus.beygram.data.speech.SpeechWord
import com.beykus.beygram.data.speech.TinyAsrModelSource
import com.beykus.beygram.domain.lyrics.LyricsAttribution
import com.beykus.beygram.domain.lyrics.LyricsDocument
import com.beykus.beygram.domain.lyrics.LyricsSourceId
import com.beykus.beygram.domain.lyrics.LyricsSyncMode
import com.beykus.beygram.domain.lyrics.RichLyricLine
import com.beykus.beygram.R
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.screens.chat.LocalSpeechSection
import com.beykus.beygram.ui.screens.chat.LocalSpeechState
import com.beykus.beygram.ui.screens.chat.LocalSpeechUi
import com.beykus.beygram.ui.screens.playback.KineticSpeechActions
import com.beykus.beygram.ui.screens.playback.KineticSpeechControls
import com.beykus.beygram.ui.screens.playback.KineticSpeechUi
import com.beykus.beygram.ui.screens.settings.SpeechSettingsContent
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class SpeechSettingsScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun modelDownloadInLiquidGlass() {
        renderSettings(DesignStyle.LiquidGlass, dark = false, downloading = true)
        compose.onNodeWithText("Recognition language").assertExists()
        compose.onNodeWithText("Downloading · 42%").assertExists()
        capture("speech_settings_glass")
    }

    @Test
    @Config(qualifiers = "de-rDE-w600dp-h960dp-xhdpi")
    fun languagePacksOnWideDarkScreen() {
        renderSettings(DesignStyle.Material3, dark = true, downloading = false)
        compose.onNodeWithText("Erkennungssprache").assertExists()
        compose.onNodeWithText("Sprachpakete").assertExists()
        capture("speech_settings_dark_de")
    }

    @Test
    fun firstTranscriptionOffersAOneTapDownload() {
        var requested = false
        compose.setContent {
            BeyGramTheme(darkTheme = true, design = design(DesignStyle.LiquidGlass)) {
                Surface {
                    LocalSpeechSection(
                        LocalSpeechUi(LocalSpeechState.NeedsModel(34), false, false, { requested = it }, {}),
                        "voice",
                    )
                }
            }
        }
        compose.onNodeWithText("Download the model (34 MiB) to continue.").assertExists()
        capture("speech_chat_first_download")
        compose.onNodeWithText("Download model").performClick()
        assertTrue(requested)
    }

    @Test
    fun transcriptCanCollapseAndReopenWithoutRecognition() {
        val transcript = SpeechTranscript("en", listOf(
            SpeechWord("See", 0, 400, false),
            SpeechWord("you", 400, 800, false),
            SpeechWord("soon.", 800, 1_200, false),
        ))
        compose.setContent {
            BeyGramTheme(darkTheme = false, design = design(DesignStyle.Default)) {
                Surface {
                    Column(Modifier.fillMaxWidth()) {
                        LocalSpeechSection(
                            LocalSpeechUi(LocalSpeechState.Ready(transcript), true, false, { error("Unexpected retry") }, {}),
                            "voice",
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("See you soon.").assertExists()
        capture("speech_chat_transcript")
        compose.onNodeWithText("Collapse").performClick()
        compose.onNodeWithText("See you soon.").assertDoesNotExist()
        compose.onNodeWithText("Expand").performClick()
        compose.onNodeWithText("See you soon.").assertExists()
    }

    @Test
    fun generatedLyricsAreLabeledWithoutAnEmptyOriginal() {
        renderLyricsControls(hasOriginal = false)
        compose.onNodeWithText("Approximate lyrics from BG Speech").assertExists()
        compose.onNodeWithText("Show original result").assertDoesNotExist()
        capture("speech_lyrics_generated")
    }

    @Test
    fun switchingToOriginalUpdatesTheLabel() {
        renderLyricsControls(hasOriginal = true)
        compose.onNodeWithText("Show original result").performClick()
        compose.onNodeWithText("Original result").assertExists()
        compose.onNodeWithText("Approximate lyrics from BG Speech").assertDoesNotExist()
        capture("speech_lyrics_original")
    }

    private fun renderLyricsControls(hasOriginal: Boolean) {
        val state = KineticSpeechUi().apply {
            document = LyricsDocument(
                syncMode = LyricsSyncMode.LineSynced,
                lines = listOf(RichLyricLine(1_000L, 2_500L, "See you soon")),
                plainText = "See you soon",
                attribution = LyricsAttribution(LyricsSourceId.LocalSpeech, "BG Speech"),
            )
        }
        compose.setContent {
            BeyGramTheme(darkTheme = true, design = design(DesignStyle.LiquidGlass)) {
                Surface {
                    KineticSpeechControls(KineticSpeechActions(
                        state = state,
                        label = R.string.bg_speech_lyrics_generate,
                        playing = false,
                        start = {},
                        hasOriginal = hasOriginal,
                        generateAnother = null,
                    ))
                }
            }
        }
    }

    private fun renderSettings(style: DesignStyle, dark: Boolean, downloading: Boolean) {
        compose.setContent {
            BeyGramTheme(darkTheme = dark, design = design(style)) {
                SpeechSettingsContent(
                    settings = SpeechSettings(true, true, SpeechLanguage("en-ru-uk", "en")),
                    models = TinyAsrModelSource.models,
                    supported = true,
                    installed = if (downloading) emptySet() else setOf("en-ru-uk"),
                    pending = if (downloading) "en-ru-uk" else null,
                    progress = 0.42f,
                    error = null,
                    onBack = {},
                    onEnabled = {},
                    onNetwork = {},
                    onLanguage = {},
                    onModel = {},
                    onCancel = {},
                )
            }
        }
    }

    private fun design(style: DesignStyle) = designFor(style, GlassQuality.Balanced, NavigationPlacement.Pinned)

    private fun capture(name: String) {
        if (java.lang.Boolean.getBoolean("roborazzi.test.record") ||
            java.lang.Boolean.getBoolean("roborazzi.test.compare")
        ) {
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
        }
    }
}
