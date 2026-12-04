package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.TextLayoutResult
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.data.appearance.NavigationPlacement
import com.beykus.beygram.data.speech.SpeechError
import com.beykus.beygram.data.speech.SpeechLanguage
import com.beykus.beygram.data.speech.SpeechModel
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
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.MessageMedia
import com.beykus.beygram.playback.PlaybackItem
import com.beykus.beygram.playback.PlaybackState
import com.beykus.beygram.ui.components.beyGramPalette
import com.beykus.beygram.ui.screens.chat.MessageBubble
import com.beykus.beygram.ui.screens.chat.SpeechTranscriptText
import com.beykus.beygram.ui.screens.chat.SpeechWordTimeline
import com.beykus.beygram.ui.screens.chat.LocalSpeechPhase
import com.beykus.beygram.ui.screens.chat.LocalSpeechState
import com.beykus.beygram.ui.screens.chat.LocalSpeechUi
import com.beykus.beygram.ui.screens.chat.DictationSetupDialog
import com.beykus.beygram.ui.screens.chat.DictationSetupUi
import com.beykus.beygram.ui.screens.playback.KineticSpeechActions
import com.beykus.beygram.ui.screens.playback.KineticSpeechControls
import com.beykus.beygram.ui.screens.playback.KineticSpeechUi
import com.beykus.beygram.ui.screens.settings.SpeechSettingsContent
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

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
    fun downloadFailureIsAnnouncedAndRetriedInPlace() {
        val view = mutableStateOf(SettingsState(failure = SpeechError.Network, failedModel = "en-ru-uk"))
        var retried: SpeechModel? = null
        renderSettingsState({ view.value }) { model ->
            retried = model
            view.value = view.value.copy(pending = model.id, progress = 0f, failure = null, failedModel = null)
        }
        val message = "No internet connection. Check your connection and retry the download."
        compose.onNodeWithText(message)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        capture("speech_settings_download_error")
        compose.onNodeWithText("Retry").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals("en-ru-uk", retried?.id) }
        compose.onNodeWithText(message).assertDoesNotExist()
        compose.onNodeWithText("Downloading · 0%").assertExists()
        compose.onNodeWithText("Cancel").assertExists()
    }

    @Test
    fun meteredFailureExplainsTheUnmeteredDownloadLimit() {
        renderSettings(DesignStyle.LiquidGlass, dark = false, downloading = false,
            failure = SpeechError.MeteredNetwork, failedModel = "en-ru-uk")
        val metered = "Downloads are limited to unmetered networks. " +
            "Connect to an unmetered network, such as Wi-Fi."
        compose.onNodeWithText(metered)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        compose.onNodeWithText("No internet connection. Check your connection and retry the download.")
            .assertDoesNotExist()
        compose.onNodeWithText("Retry").assertIsEnabled()
        capture("speech_settings_metered_error")
    }

    @Test
    fun removalFailureRetryRepeatsTheSameModel() {
        val view = mutableStateOf(SettingsState(
            installed = setOf("en-ru-uk"), failure = SpeechError.Storage, failedModel = "en-ru-uk"))
        var removals = 0
        renderSettingsState({ view.value }, style = DesignStyle.Material3) { model ->
            if (model.id == "en-ru-uk") removals++
        }
        compose.onNodeWithText("Not enough space or the model could not be saved.")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        compose.onNodeWithText("Remove model").assertExists()
        compose.onNodeWithText("Retry").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, removals) }
    }

    @Test
    @Config(qualifiers = "de-rDE-w320dp-h740dp-xhdpi")
    fun downloadErrorNoticeFitsNarrowDarkScreen() {
        renderSettings(DesignStyle.Signature, dark = true, downloading = false,
            failure = SpeechError.Network, failedModel = "fr-de")
        compose.onNodeWithText("Keine Internetverbindung. Verbindung prüfen und erneut versuchen.")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        compose.onNodeWithText("Wiederholen").assertIsEnabled()
        capture("speech_settings_error_narrow_dark")
    }

    @Test
    @Config(qualifiers = "de-rDE-w320dp-h740dp-xhdpi")
    fun meteredErrorNoticeFitsNarrowDarkScreen() {
        renderSettings(DesignStyle.Signature, dark = true, downloading = false,
            failure = SpeechError.MeteredNetwork, failedModel = "fr-de")
        compose.onNodeWithText(
            "Downloads sind nur in nicht getakteten Netzen erlaubt. " +
                "Mit einem nicht getakteten Netz verbinden, zum Beispiel WLAN.",
        ).assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        compose.onNodeWithText("Wiederholen").assertIsEnabled()
        capture("speech_settings_metered_error_narrow_dark")
    }

    @Test
    fun firstTranscriptionOffersAOneTapDownload() {
        val state = mutableStateOf<LocalSpeechState?>(null)
        showSpeechBubble(state = { state.value }, dark = true, request = { retry ->
            state.value = if (retry) LocalSpeechState.Pending(0.42f, LocalSpeechPhase.DownloadingModel)
            else LocalSpeechState.NeedsModel(34)
        })
        capture("speech_chat_voice_unrequested")
        compose.onNodeWithContentDescription("Transcribe").performClick()
        compose.onNodeWithText("Download the model (34 MiB) to continue.").assertExists()
        capture("speech_chat_first_download")
        compose.onNodeWithText("Download model").performClick()
        compose.onNodeWithText("Downloading model…").assertExists()
        capture("speech_chat_model_progress")
    }

    @Test
    fun inputDownloadIsNotAnnouncedAsTranscribingAndCanBeReopened() {
        val state = mutableStateOf<LocalSpeechState?>(null)
        showSpeechBubble(state = { state.value }, request = { retry ->
            check(!retry)
            state.value = LocalSpeechState.Pending(null, LocalSpeechPhase.DownloadingInput)
        })

        compose.onNodeWithContentDescription("Transcribe").performClick()
        compose.onNodeWithText("Downloading audio…").assertExists()
        compose.onNodeWithText("Transcribing…").assertDoesNotExist()
        val downloading = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Downloading audio…")
        compose.onNodeWithContentDescription("Hide transcription").assert(downloading).performClick()
        compose.onNodeWithText("Downloading audio…").assertDoesNotExist()
        compose.onNodeWithContentDescription("Show transcription").assert(downloading).performClick()
        compose.onNodeWithText("Downloading audio…").assertExists()

        compose.runOnIdle { state.value = LocalSpeechState.Pending(null, LocalSpeechPhase.Recognizing) }
        compose.onNodeWithText("Downloading audio…").assertDoesNotExist()
        compose.onNodeWithText("Transcribing…").assertExists()
        compose.onNodeWithContentDescription("Hide transcription")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Transcribing…"))
    }

    @Test
    fun transcriptCanCollapseAndReopenWithoutRecognition() {
        val transcript = SpeechTranscript("en", listOf(
            SpeechWord("See", 0, 400, false),
            SpeechWord("you", 400, 800, false),
            SpeechWord("soon.", 800, 1_200, false),
        ))
        showSpeechBubble(state = { LocalSpeechState.Ready(transcript) }, request = { error("Unexpected retry") })
        compose.onNodeWithText("See you soon.").assertExists()
        compose.onNodeWithText("Copy").assertDoesNotExist()
        capture("speech_chat_transcript")
        compose.onNodeWithContentDescription("Hide transcription").performClick()
        compose.onNodeWithText("See you soon.").assertDoesNotExist()
        capture("speech_chat_voice_collapsed")
        compose.onNodeWithContentDescription("Show transcription").performClick()
        compose.onNodeWithText("See you soon.").assertExists()
    }

    @Test
    @Config(qualifiers = "de-rDE-w320dp-h740dp-xhdpi")
    fun longOutgoingVoiceAndLargeTextFitTheChat() {
        val sentence = "Wir treffen uns morgen früh am Bahnhof. Bring bitte warme Kleidung und etwas zu trinken mit."
        val transcript = SpeechTranscript("de", sentence.split(" ").mapIndexed { index, token ->
            SpeechWord(token, index * 400L, (index + 1) * 400L, false)
        })
        showSpeechBubble(state = { LocalSpeechState.Ready(transcript) }, dark = true, outgoing = true,
            fontScale = 1.35f, style = DesignStyle.Material3)
        compose.onNodeWithText(sentence).assertExists()
        capture("speech_chat_voice_long_outgoing")
    }

    @Test
    fun collapsedVideoNoteStillAnnouncesTheRequiredSpeechModel() {
        val state = mutableStateOf<LocalSpeechState?>(null)
        var requests = 0
        showSpeechBubble(state = { state.value }, kind = MediaKind.VideoNote, outgoing = true, request = { retry ->
            check(!retry)
            requests++
            state.value = LocalSpeechState.NeedsModel(34)
        })

        compose.onNodeWithContentDescription("Transcribe").performClick()
        val prompt = "Download the model (34 MiB) to continue."
        val needsModel = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, prompt)
        compose.onNodeWithText(prompt).assertExists()
        compose.onNodeWithContentDescription("Hide transcription").assert(needsModel).performClick()

        compose.onNodeWithText(prompt).assertDoesNotExist()
        compose.onNodeWithContentDescription("Show transcription").assert(needsModel).performClick()
        compose.onNodeWithText(prompt).assertExists()
        compose.runOnIdle { assertEquals(1, requests) }
    }

    @Test
    fun videoNoteShowsACompactRetry() {
        val state = mutableStateOf<LocalSpeechState?>(LocalSpeechState.Failed(SpeechError.Download))
        showSpeechBubble(state = { state.value }, kind = MediaKind.VideoNote, outgoing = true,
            request = { state.value = LocalSpeechState.Pending(null) })
        compose.onNodeWithText("Could not download the model.").assertExists()
        capture("speech_chat_video_note_error")
        compose.onNodeWithText("Retry").performClick()
        compose.onNodeWithContentDescription("Hide transcription").assertExists()
    }

    @Test
    fun firstDictationDownloadEndsAtAnExplicitStartStep() {
        var downloadRequested = false
        var recordingStarted = false
        val state = mutableStateOf(DictationSetupUi(
            modelAvailable = true,
            modelSizeMiB = 34L,
            downloading = false,
            progress = 0f,
            failure = null,
            readyToStart = false,
        ))
        compose.setContent {
            BeyGramTheme(darkTheme = false, design = design(DesignStyle.LiquidGlass)) {
                DictationSetupDialog(
                    state.value,
                    secure = false,
                    onDownload = {
                        downloadRequested = true
                        state.value = state.value.copy(downloading = true, progress = 0.42f)
                    },
                    onStart = { recordingStarted = true },
                    onCancel = {},
                )
            }
        }
        compose.onNodeWithText("Download the model (34 MiB) to continue.").assertExists()
        capture("speech_dictation_first_download")
        compose.onNodeWithText("Download model").performClick()
        assertTrue(downloadRequested)
        compose.onNodeWithText("Downloading model…").assertExists()
        capture("speech_dictation_model_progress")

        compose.runOnIdle { state.value = state.value.copy(downloading = false, progress = 1f, readyToStart = true) }
        compose.onNodeWithText("Model ready").assertExists()
        compose.onNodeWithText("Start dictation when you’re ready.").assertExists()
        assertTrue("Model completion must not start microphone capture", !recordingStarted)
        capture("speech_dictation_ready")
        compose.onNodeWithText("Start dictation").performClick()
        assertTrue(recordingStarted)
    }

    @Test
    @Config(qualifiers = "de-rDE-w320dp-h740dp-xhdpi")
    fun dictationReadyStepFitsNarrowDarkSignatureStyle() {
        compose.setContent {
            BeyGramTheme(darkTheme = true, design = design(DesignStyle.Signature)) {
                DictationSetupDialog(
                    DictationSetupUi(
                        modelAvailable = true,
                        modelSizeMiB = 34L,
                        downloading = false,
                        progress = 1f,
                        failure = null,
                        readyToStart = true,
                    ),
                    secure = false,
                    onDownload = {},
                    onStart = {},
                    onCancel = {},
                )
            }
        }
        compose.onNodeWithText("Modell bereit").assertExists()
        compose.onNodeWithText("Diktat starten").assertExists()
        capture("speech_dictation_ready_de_narrow_dark")
    }

    @Test
    fun highlightKeepsWrappedTextBounds() {
        val sentence = "The words stay in the same place during playback."
        val transcript = SpeechTranscript("en", sentence.split(" ").mapIndexed { index, token ->
            SpeechWord(token, index * 400L, (index + 1) * 400L, false)
        })
        val active = mutableIntStateOf(-1)
        var accent = androidx.compose.ui.graphics.Color.Unspecified
        compose.setContent {
            BeyGramTheme(darkTheme = false, design = design(DesignStyle.LiquidGlass)) {
                accent = beyGramPalette().accent
                Surface {
                    Box(Modifier.width(180.dp).padding(10.dp)) {
                        SpeechTranscriptText(
                            transcript,
                            highlightedWord = { active.intValue },
                            dimUnspoken = true,
                            spokenWord = { active.intValue },
                        )
                    }
                }
            }
        }
        val text = compose.onNodeWithText(sentence)
        val before = text.fetchSemanticsNode().boundsInRoot
        val initialLayouts = mutableListOf<TextLayoutResult>()
        text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(initialLayouts) }
        val beforeStartSpans = initialLayouts.single().layoutInput.text.spanStyles
        assertTrue(beforeStartSpans.isNotEmpty())
        val initialAlphas = beforeStartSpans.map { it.item.color.alpha }.distinct()
        assertTrue(
            "Expected 50% future text alpha; actual alpha values: $initialAlphas",
            initialAlphas.all { abs(it - 0.5f) <= SRGB_ALPHA_HALF_STEP },
        )
        compose.runOnIdle { active.intValue = 5 }
        assertEquals(before, text.fetchSemanticsNode().boundsInRoot)
        val layouts = mutableListOf<TextLayoutResult>()
        text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(initialLayouts.single().lineCount, layouts.single().lineCount)
        val spans = layouts.single().layoutInput.text.spanStyles
        assertTrue(spans.any { it.item.color == accent })
        val faded = spans.filter { it.item.color != accent }
        assertTrue(faded.isNotEmpty())
        val fadedAlphas = faded.map { it.item.color.alpha }.distinct()
        assertTrue(
            "Expected 50% future text alpha; actual alpha values: $fadedAlphas",
            fadedAlphas.all { abs(it - 0.5f) <= SRGB_ALPHA_HALF_STEP },
        )
        capture("speech_chat_highlight")
    }

    @Test
    fun longSilenceClearsThePreviousWordHighlight() {
        val key = "voice-with-long-silence"
        val transcript = SpeechTranscript("en", listOf(
            SpeechWord("Wait", 0, 300, false),
            SpeechWord("here.", 400, 700, false),
            SpeechWord("Thanks", 4_000, 4_500, false),
        ))
        val timeline = SpeechWordTimeline(transcript.words)
        val playback = PlaybackState(
            item = PlaybackItem(key, MediaKind.Voice, "/offline.ogg", "", 6),
            started = true,
            playing = true,
            intentPlaying = true,
            positionMs = 2_000,
            durationMs = 6_000,
        )
        val active = mutableIntStateOf(timeline.activeWord(key, playback))
        val spoken = timeline.spokenWord(key, playback)
        var accent = androidx.compose.ui.graphics.Color.Unspecified
        compose.setContent {
            BeyGramTheme(darkTheme = false, design = design(DesignStyle.LiquidGlass)) {
                accent = beyGramPalette().accent
                Surface {
                    Box(Modifier.width(180.dp).padding(10.dp)) {
                        SpeechTranscriptText(
                            transcript,
                            highlightedWord = { active.intValue },
                            dimUnspoken = true,
                            spokenWord = { spoken },
                        )
                    }
                }
            }
        }
        val text = compose.onNodeWithText(transcript.text)
        val layouts = mutableListOf<TextLayoutResult>()
        text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(-1, active.intValue)
        assertEquals(1, spoken)
        val spans = layouts.single().layoutInput.text.spanStyles
        assertTrue("Long silence should clear the stale word highlight", spans.none { it.item.color == accent })
        assertEquals("Only the upcoming word should be dimmed", 1, spans.size)
        assertTrue(abs(spans.single().item.color.alpha - 0.5f) <= SRGB_ALPHA_HALF_STEP)
        capture("speech_chat_highlight_long_silence_after")
    }

    @Test
    fun transcriptWithoutValidTimingsIsNotDimmed() {
        val transcript = SpeechTranscript("en", listOf(
            SpeechWord("No", -1, -1, false),
            SpeechWord("usable", 0, 0, false),
            SpeechWord("timings.", 5, 3, false),
        ))
        val timeline = SpeechWordTimeline(transcript.words)
        assertTrue("Transcript has no usable timing", !timeline.hasTimings)
        compose.setContent {
            BeyGramTheme(darkTheme = false, design = design(DesignStyle.LiquidGlass)) {
                Surface {
                    Box(Modifier.width(180.dp).padding(10.dp)) {
                        SpeechTranscriptText(
                            transcript,
                            highlightedWord = { timeline.activeWord("voice", PlaybackState()) },
                            dimUnspoken = true,
                            spokenWord = { timeline.spokenWord("voice", PlaybackState()) },
                        )
                    }
                }
            }
        }
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(transcript.text)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue(
            "No valid timings must not dim the whole transcript",
            layouts.single().layoutInput.text.spanStyles.isEmpty(),
        )
        capture("speech_chat_highlight_without_timings")
    }

    @Test
    fun rtlTranscriptKeepsItsTextAndBounds() {
        val text = "שלום עולם"
        val transcript = SpeechTranscript("he", listOf(
            SpeechWord("שלום", 0, 300, false),
            SpeechWord("עולם", 300, 700, false),
        ))
        val active = mutableIntStateOf(0)
        compose.setContent {
            BeyGramTheme(darkTheme = true, design = design(DesignStyle.Material3)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface {
                        Box(Modifier.width(180.dp).padding(10.dp)) {
                            SpeechTranscriptText(
                                transcript,
                                highlightedWord = { active.intValue },
                                dimUnspoken = true,
                                spokenWord = { active.intValue },
                            )
                        }
                    }
                }
            }
        }
        val node = compose.onNodeWithText(text)
        val bounds = node.fetchSemanticsNode().boundsInRoot
        assertTrue(bounds.width > 0f && bounds.height > 0f)
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue(layouts.single().lineCount > 0)
        capture("speech_chat_rtl_highlight")
    }

    private fun showSpeechBubble(
        state: () -> LocalSpeechState?,
        kind: MediaKind = MediaKind.Voice,
        dark: Boolean = false,
        outgoing: Boolean = false,
        fontScale: Float = 1f,
        style: DesignStyle = DesignStyle.LiquidGlass,
        request: (Boolean) -> Unit = {},
    ) {
        val media = MessageMedia(kind, 1, durationSeconds = 12, waveform = List(48) { ((it * 7) % 29) + 2 })
        val message = ChatMessage(113, 1, "", "12:04", outgoing, media = media)
        val file = MutableStateFlow(MediaFileState(1))
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                BeyGramTheme(darkTheme = dark, design = design(style)) {
                    Surface(color = beyGramPalette().screen) {
                        Column(Modifier.padding(vertical = 12.dp)) {
                            MessageBubble(
                                message,
                                observeFile = { file },
                                onDownloadFile = {},
                                onOpen = {},
                                onReaction = { _, _ -> },
                                observeCustomEmoji = { MutableStateFlow(null) },
                                localSpeech = LocalSpeechUi(state(), !outgoing, false, request, {}),
                            )
                        }
                    }
                }
            }
        }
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

    private fun renderSettings(
        style: DesignStyle,
        dark: Boolean,
        downloading: Boolean,
        failure: SpeechError? = null,
        failedModel: String? = null,
    ) {
        compose.setContent {
            BeyGramTheme(darkTheme = dark, design = design(style)) {
                SpeechSettingsContent(
                    settings = SpeechSettings(true, true, SpeechLanguage("en-ru-uk", "en")),
                    models = TinyAsrModelSource.models,
                    supported = true,
                    installed = if (downloading) emptySet() else setOf("en-ru-uk"),
                    pending = if (downloading) "en-ru-uk" else null,
                    progress = 0.42f,
                    error = failure,
                    failed = failedModel,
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

    /** Renders the settings from a mutable [SettingsState], so a test can drive one state into the next. */
    private fun renderSettingsState(
        state: () -> SettingsState,
        style: DesignStyle = DesignStyle.LiquidGlass,
        dark: Boolean = false,
        onModel: (SpeechModel) -> Unit,
    ) {
        compose.setContent {
            BeyGramTheme(darkTheme = dark, design = design(style)) {
                val view = state()
                SpeechSettingsContent(
                    settings = SpeechSettings(true, true, SpeechLanguage("en-ru-uk", "en")),
                    models = TinyAsrModelSource.models,
                    supported = true,
                    installed = view.installed,
                    pending = view.pending,
                    progress = view.progress,
                    error = view.failure,
                    failed = view.failedModel,
                    onBack = {},
                    onEnabled = {},
                    onNetwork = {},
                    onLanguage = {},
                    onModel = onModel,
                    onCancel = {},
                )
            }
        }
    }

    private fun design(style: DesignStyle) = designFor(style, GlassQuality.Balanced, NavigationPlacement.Pinned)

    /** The slice of [SpeechSettingsContent] state a download-failure test drives through. */
    private data class SettingsState(
        val installed: Set<String> = emptySet(),
        val pending: String? = null,
        val progress: Float = 0f,
        val failure: SpeechError? = null,
        val failedModel: String? = null,
    )

    private fun capture(name: String) {
        if (java.lang.Boolean.getBoolean("roborazzi.test.record") ||
            java.lang.Boolean.getBoolean("roborazzi.test.compare")
        ) {
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
        }
    }

    private companion object {
        // Compose stores sRGB color channels in 8 bits: alpha 0.5 rounds to 128/255.
        const val SRGB_ALPHA_HALF_STEP = 0.5f / 255f + 0.000001f
    }
}
