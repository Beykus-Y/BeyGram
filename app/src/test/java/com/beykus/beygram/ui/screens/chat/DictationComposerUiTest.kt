package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import com.beykus.beygram.R
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.accessibility.LocalSystemReducedMotion
import com.beykus.beygram.ui.motion.MotionToken
import com.beykus.beygram.ui.motion.rememberMotionSpec
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS-w360dp-h780dp-xhdpi")
class DictationComposerUiTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun speechSettingsRequireAnIdleSessionWithoutSetupOrPermissionHandoff() {
        assertTrue(mayOpenDictationSettings(DictationUiState(), setupOpen = false, permissionPending = false))
        for (phase in DictationPhase.entries - DictationPhase.Idle) {
            assertEquals(phase.name, false, mayOpenDictationSettings(
                DictationUiState(phase = phase, hasVoice = true), setupOpen = false, permissionPending = false,
            ))
        }
        assertEquals(false, mayOpenDictationSettings(DictationUiState(), setupOpen = true, permissionPending = false))
        assertEquals(false, mayOpenDictationSettings(DictationUiState(), setupOpen = false, permissionPending = true))
    }

    @Test
    fun sharedVoiceBackKeepsPausedTakeUnlessDiscardIsConfirmed() {
        val rawPcm = java.util.concurrent.atomic.AtomicReference<java.io.File?>()
        lateinit var session: DictationSession
        lateinit var dispatchBack: () -> Unit
        lateinit var stayLabel: String
        lateinit var discardLabel: String
        var routePops = 0
        var handoffs = 0
        rule.setContent {
            BeyGramTheme {
                val context = androidx.compose.ui.platform.LocalContext.current
                val scope = androidx.compose.runtime.rememberCoroutineScope()
                val dispatcher = checkNotNull(androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current)
                    .onBackPressedDispatcher
                stayLabel = androidx.compose.ui.res.stringResource(R.string.bg_speech_leave_stay)
                discardLabel = androidx.compose.ui.res.stringResource(R.string.bg_speech_leave_discard)
                dispatchBack = dispatcher::onBackPressed
                session = androidx.compose.runtime.remember {
                    DictationSession(
                        context = context,
                        scope = scope,
                        service = com.beykus.beygram.data.speech.SpeechService.get(context),
                        language = com.beykus.beygram.data.speech.SpeechLanguage(modelId = "missing-test-model", code = "en"),
                        canCapture = { true },
                        onRecording = {},
                        onText = { handoffs++; true },
                        onVoice = { handoffs++ },
                        captureAudio = { file, _, _, _, _ ->
                            file.writeBytes(byteArrayOf(1, 2))
                            rawPcm.set(file)
                            kotlinx.coroutines.awaitCancellation()
                        },
                    )
                }
                androidx.compose.runtime.DisposableEffect(session) { onDispose { session.dispose() } }
                val headerBack = dictationBackNavigation(
                    dictation = ChatDictation(
                        ui = session.ui,
                        startVoiceNote = session::startVoiceNote,
                        pause = session::pause,
                        resume = session::resume,
                        finish = session::finish,
                        cancel = session::cancel,
                        sendVoice = session::sendVoice,
                        insertPartial = session::reviewPartial,
                    ),
                    handlesSystemBack = true,
                    secure = false,
                    onBack = { routePops++ },
                )
                androidx.compose.material3.TextButton(
                    onClick = headerBack.back,
                    modifier = Modifier.testTag("fixture_chat_header_back"),
                ) { androidx.compose.material3.Text("Header back") }
            }
        }

        rule.runOnIdle { session.startVoiceNote() }
        rule.waitUntil(timeoutMillis = 5_000) { rawPcm.get()?.isFile == true }
        rule.runOnIdle {
            assertEquals(DictationPhase.Listening, session.ui.value.phase)
            // This is the same release operation used by the shared microphone in ChatComposerSection.
            session.pause()
            dispatchBack()
        }
        rule.onNodeWithText(stayLabel).assertIsDisplayed().performClick()
        rule.runOnIdle {
            assertEquals(0, routePops)
            assertEquals(0, handoffs)
            assertEquals(DictationPhase.Paused, session.ui.value.phase)
            assertTrue(rawPcm.get()?.isFile == true)
        }

        rule.onNodeWithTag("fixture_chat_header_back").performClick()
        rule.onNodeWithText(discardLabel).assertIsDisplayed().performClick()
        rule.runOnIdle {
            assertEquals(1, routePops)
            assertEquals(0, handoffs)
            assertEquals(DictationPhase.Idle, session.ui.value.phase)
            assertTrue(rawPcm.get()?.isFile == false)
        }
    }

    @Test
    fun markUnreadBackRunsOnlyAfterConfirmationAndRetainsTakeIfActionFails() {
        val ui = mutableStateOf(DictationUiState(phase = DictationPhase.Reviewing, reviewedText = "Keep this"))
        var outcome = kotlinx.coroutines.CompletableDeferred<Boolean>()
        var discards = 0
        var routePops = 0
        var marks = 0
        lateinit var stayLabel: String
        lateinit var discardLabel: String
        rule.setContent {
            BeyGramTheme {
                stayLabel = androidx.compose.ui.res.stringResource(R.string.bg_speech_leave_stay)
                discardLabel = androidx.compose.ui.res.stringResource(R.string.bg_speech_leave_discard)
                val chatBack = dictationBackNavigation(
                    dictation = ChatDictation(
                        ui = ui,
                        startVoiceNote = null,
                        pause = {},
                        resume = {},
                        finish = {},
                        cancel = { discards++; ui.value = DictationUiState() },
                        sendVoice = {},
                        insertPartial = {},
                    ),
                    handlesSystemBack = true,
                    secure = false,
                    onBack = { routePops++ },
                )
                androidx.compose.material3.TextButton(
                    onClick = {
                        chatBack.afterSuccessfulAction {
                            marks++
                            outcome.await()
                        }
                    },
                    modifier = Modifier.testTag("fixture_mark_unread"),
                ) { androidx.compose.material3.Text("Mark unread") }
            }
        }

        rule.onNodeWithTag("fixture_mark_unread").performClick()
        rule.onNodeWithText(stayLabel).assertIsDisplayed().performClick()
        rule.runOnIdle {
            assertEquals(0, marks)
            assertEquals(0, discards)
            assertEquals(0, routePops)
            assertEquals("Keep this", ui.value.reviewedText)
        }

        rule.onNodeWithTag("fixture_mark_unread").performClick()
        rule.onNodeWithText(discardLabel).performClick()
        rule.onNodeWithText(discardLabel).assertIsNotEnabled()
        rule.runOnIdle {
            assertEquals(1, marks)
            assertEquals(0, discards)
            assertEquals(0, routePops)
            outcome.complete(false)
        }
        rule.onNodeWithText(discardLabel).assertDoesNotExist()
        rule.runOnIdle {
            assertEquals("Keep this", ui.value.reviewedText)
            assertEquals(0, discards)
            assertEquals(0, routePops)
            outcome = kotlinx.coroutines.CompletableDeferred()
        }

        rule.onNodeWithTag("fixture_mark_unread").performClick()
        rule.onNodeWithText(discardLabel).performClick()
        rule.runOnIdle {
            assertEquals(2, marks)
            assertEquals(0, discards)
            assertEquals(0, routePops)
            outcome.complete(true)
        }
        rule.onNodeWithText(discardLabel).assertDoesNotExist()
        rule.runOnIdle {
            assertEquals(2, marks)
            assertEquals(1, discards)
            assertEquals(1, routePops)
            assertEquals(DictationPhase.Idle, ui.value.phase)
        }
    }

    @Test
    fun listeningShowsTheLiveTextAndExplicitControls() {
        var paused = false
        var canceled = false
        var voiceSent = false
        rule.setContent {
            BeyGramTheme {
                Box(Modifier.width(320.dp)) {
                    DictationLiveSurface(
                        ui = DictationUiState(
                            phase = DictationPhase.Listening,
                            elapsedMs = 3_400,
                            stableText = "hello",
                            draftText = "wor",
                        ),
                        onPause = { paused = true },
                        onResume = {},
                        onCancel = { canceled = true },
                        onSendVoice = { voiceSent = true },
                    )
                }
            }
        }

        rule.onNodeWithText("0:03").assertExists()
        rule.onNodeWithText("Listening…").assertExists()
        rule.onNodeWithText("hello wor").assertExists()
        rule.onNodeWithText("Send voice message").assertIsDisplayed().performClick()
        rule.onNodeWithContentDescription("Pause").performClick()
        rule.onNodeWithContentDescription("Cancel dictation").performClick()
        rule.runOnIdle {
            assertTrue(paused)
            assertTrue(canceled)
            assertTrue(voiceSent)
        }
    }

    @Test
    @Config(qualifiers = "de-rDE-w360dp-h780dp-xhdpi")
    fun compactVoiceSendAndDictationEntryRemainDistinctAccessibleActionsInRtl() {
        var sentVoice = false
        var startedDictation = false
        rule.setContent {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides LayoutDirection.Rtl) {
                BeyGramTheme {
                    Column {
                        DictationEntryAction(enabled = true) { startedDictation = true }
                        Box(Modifier.width(220.dp)) {
                            DictationLiveSurface(
                                ui = DictationUiState(
                                    phase = DictationPhase.Listening,
                                    elapsedMs = 2_000,
                                    stableText = "Hallo",
                                    hasVoice = true,
                                ),
                                onPause = {},
                                onResume = {},
                                onCancel = {},
                                onSendVoice = { sentVoice = true },
                            )
                        }
                    }
                }
            }
        }

        rule.onNodeWithContentDescription("Nachricht diktieren. Text bleibt als Entwurf")
            .assertIsDisplayed().assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
            .performClick()
        rule.onNodeWithContentDescription("Sprachnachricht senden")
            .assertIsDisplayed().assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
            .performClick()
        rule.runOnIdle {
            assertTrue(startedDictation)
            assertTrue(sentVoice)
        }
    }

    @Test
    @Config(qualifiers = "ru-rRU-w360dp-h780dp-xhdpi")
    fun russianDictationEntryKeepsItsDraftMeaningAndTouchTarget() {
        rule.setContent {
            BeyGramTheme {
                DictationEntryAction(enabled = true) {}
            }
        }

        rule.onNodeWithContentDescription("Надиктовать сообщение. Текст останется черновиком")
            .assertIsDisplayed().assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
    }

    @Test
    fun pausedShowsResumeInsteadOfPause() {
        rule.setContent {
            BeyGramTheme {
                DictationLiveSurface(
                    ui = DictationUiState(phase = DictationPhase.Paused, stableText = "hello"),
                    onPause = {},
                    onResume = {},
                    onCancel = {},
                    onSendVoice = {},
                )
            }
        }
        rule.onNodeWithText("Paused").assertExists()
        rule.onNodeWithContentDescription("Resume").assertExists()
        rule.onNodeWithContentDescription("Pause").assertDoesNotExist()
    }

    @Test
    fun failureKeepsTheTextAndTheVoiceRecordingAvailable() {
        var inserted = false
        var voiceSent = false
        val failure = DictationUiState(
            phase = DictationPhase.Failed,
            stableText = "hello",
            failure = R.string.bg_speech_recognition_error,
            hasVoice = true,
        )
        rule.setContent {
            BeyGramTheme {
                Column {
                    DictationLiveSurface(
                        ui = failure,
                        onPause = {},
                        onResume = {},
                        onCancel = {},
                        onSendVoice = { voiceSent = true },
                    )
                    DictationFinishControl({ failure }) { inserted = true }
                }
            }
        }
        rule.onNodeWithText("Could not transcribe the recording.").assertExists()
        rule.onNodeWithText("The voice recording is kept.").assertExists()
        rule.onNodeWithText("Insert text").performClick()
        rule.onNodeWithText("Send voice message").performClick()
        rule.runOnIdle {
            assertTrue(inserted)
            assertTrue(voiceSent)
        }
    }

    @Test
    fun finishControlIsOnlyEnabledForALiveOrFailedSession() {
        var finished = false
        rule.setContent {
            BeyGramTheme {
                DictationFinishControl(
                    { DictationUiState(phase = DictationPhase.Listening) },
                ) { finished = true }
            }
        }
        rule.onNodeWithContentDescription("Finish and keep text in draft").assertIsEnabled().performClick()
        rule.runOnIdle { assertTrue(finished) }
    }

    @Test
    fun finishControlIsDisabledWhileFinalizing() {
        rule.setContent {
            BeyGramTheme {
                DictationFinishControl({ DictationUiState(phase = DictationPhase.Finalizing) }) {}
            }
        }
        rule.onNodeWithContentDescription("Finish and keep text in draft").assertIsNotEnabled()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun idleRecorderExposesDictationAsAnExplicitAccessibilityActionWithoutChangingItsPrimaryAction() {
        val ui = mutableStateOf(DictationUiState())
        val locked = mutableStateOf(false)
        var dictated = 0
        var accessibleVoiceStarts = 0
        var modeToggles = 0
        rule.setContent {
            BeyGramTheme {
                Row(
                    Modifier.width(360.dp).testTag("empty_composer_row"),
                    verticalAlignment = androidx.compose.ui.Alignment.Bottom,
                ) {
                    if (ui.value.isActive) DictationVoiceRecordingDock(
                        ui = ui.value,
                        locked = locked.value,
                        modifier = Modifier.weight(1f),
                        onPause = {},
                        onResume = {},
                        onCancel = { ui.value = DictationUiState() },
                        onUseText = {},
                    ) else FormattingTextField(
                        value = "",
                        entities = emptyList(),
                        onChange = {},
                        onEntitiesChange = {},
                        placeholder = "Message",
                        locked = false,
                        isError = false,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    RecordingControlButton(
                        mode = com.beykus.beygram.data.media.ComposerRecordingMode.Voice,
                        active = ui.value.isActive,
                        canceling = false,
                        enabled = true,
                        onTap = { modeToggles++ },
                        onStart = {},
                        onAccessibleStart = { accessibleVoiceStarts++ },
                        onCanceling = {},
                        onLock = {},
                        onRelease = {},
                        idleActionLabel = "Speak a message",
                        onIdleAction = {
                            beginHandsFreeDictation(locked) {
                                dictated++
                                ui.value = DictationUiState(phase = DictationPhase.Listening, stableText = "live preview")
                            }
                        },
                        idleDictationAvailable = true,
                    )
                }
            }
        }

        rule.onNodeWithTag("empty_composer_row").assertHeightIsEqualTo(48.dp)
        val recorder = rule.onNodeWithContentDescription("Start hands-free voice recording")
        rule.onNodeWithTag("dictation_recorder_hint", useUnmergedTree = true).assertIsDisplayed()
        recorder.assertIsDisplayed().performCustomAccessibilityActionWithLabel("Speak a message")
        rule.onNodeWithTag("dictation_locked_preview").assertIsDisplayed()
        rule.onNodeWithContentDescription("Cancel dictation").performClick()
        rule.onNodeWithTag("dictation_locked_preview").assertDoesNotExist()
        rule.onNodeWithText("Message").assertIsDisplayed()
        rule.runOnIdle {
            assertEquals("The explicit action starts text dictation only", 1, dictated)
            assertEquals("The explicit action does not also start a voice recording", 0, accessibleVoiceStarts)
            assertEquals("The explicit action does not toggle voice/video mode", 0, modeToggles)
        }

        // Android performClick injects a touch tap, which intentionally switches recorder mode.
        recorder.performSemanticsAction(SemanticsActions.OnClick)
        rule.runOnIdle {
            assertEquals("The recorder's primary accessibility action is preserved", 1, accessibleVoiceStarts)
            assertEquals(1, dictated)
            assertEquals(0, modeToggles)
        }
    }

    @Test
    fun ordinaryVoiceRecorderStartsHandsFreeThroughTheSameSemanticsAction() {
        var accessibleVoiceStarts = 0
        var modeToggles = 0
        rule.setContent {
            BeyGramTheme {
                RecordingControlButton(
                    mode = com.beykus.beygram.data.media.ComposerRecordingMode.Voice,
                    active = false,
                    canceling = false,
                    enabled = true,
                    onTap = { modeToggles++ },
                    onStart = { error("Accessibility must not enter the touch gesture path") },
                    onAccessibleStart = { accessibleVoiceStarts++ },
                    onCanceling = {},
                    onLock = {},
                    onRelease = {},
                )
            }
        }

        rule.onNodeWithContentDescription("Start hands-free voice recording")
            .performSemanticsAction(SemanticsActions.OnClick)
        rule.runOnIdle {
            assertEquals(1, accessibleVoiceStarts)
            assertEquals(0, modeToggles)
        }
    }

    @Test
    fun heldVoiceKeepsOneRecordingRowAndReleaseRevealsTheExplicitChoices() {
        val ui = mutableStateOf(DictationUiState(phase = DictationPhase.Listening, stableText = "stable phrase", draftText = "provisional"))
        val locked = mutableStateOf(false)
        var voiceSent = false
        var inserted = false
        rule.setContent {
            BeyGramTheme {
                Row(Modifier.width(320.dp), verticalAlignment = androidx.compose.ui.Alignment.Bottom) {
                    DictationVoiceRecordingDock(
                        ui = ui.value,
                        locked = locked.value,
                        modifier = Modifier.weight(1f),
                        onPause = { ui.value = ui.value.copy(phase = DictationPhase.Paused) },
                        onResume = { ui.value = ui.value.copy(phase = DictationPhase.Listening) },
                        onCancel = { ui.value = DictationUiState() },
                        onUseText = { inserted = true },
                    )
                    RecordingControlButton(
                        mode = com.beykus.beygram.data.media.ComposerRecordingMode.Voice,
                        active = ui.value.isActive,
                        canceling = false,
                        enabled = true,
                        onTap = { if (ui.value.isActive) voiceSent = true },
                        onStart = {},
                        onAccessibleStart = {},
                        onCanceling = {},
                        onLock = {},
                        onRelease = { cancel ->
                            check(!cancel)
                            locked.value = true
                            ui.value = ui.value.copy(phase = DictationPhase.Paused)
                        },
                        activeDescription = "Send voice message",
                        activeIcon = Icons.AutoMirrored.Rounded.Send,
                        activeEnabled = ui.value.canSendVoice,
                        onActiveClick = { voiceSent = true },
                        activeActionLabel = "Send voice message",
                        onActiveAction = { voiceSent = true },
                    )
                }
            }
        }

        rule.onNodeWithTag("dictation_voice_recording_dock").assertIsDisplayed()
            .assertHeightIsEqualTo(ComposerButtonSize)
        rule.onNodeWithTag("dictation_voice_status").assertIsDisplayed()
        rule.onNodeWithTag("dictation_locked_preview").assertDoesNotExist()
        rule.onNodeWithTag("dictation_pause").assertDoesNotExist()
        rule.onNodeWithTag("dictation_cancel").assertDoesNotExist()
        rule.onNodeWithTag("dictation_use_text").assertDoesNotExist()

        rule.onNodeWithTag("recording_control_button", useUnmergedTree = true).performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 20L)
            up()
        }
        rule.runOnIdle {
            assertEquals(DictationPhase.Paused, ui.value.phase)
            assertTrue("release must not send or insert anything", !voiceSent && !inserted)
        }
        rule.onNodeWithTag("dictation_locked_preview").assertIsDisplayed()
        rule.onNodeWithTag("dictation_resume").assertIsDisplayed()
        rule.onNodeWithContentDescription("Cancel dictation").assertIsDisplayed()
        rule.onNodeWithText("To draft").assertIsDisplayed()
        rule.onNodeWithTag("dictation_audio_send_indicator", useUnmergedTree = true).assertExists()
        rule.onNodeWithContentDescription("Send voice message").assertIsDisplayed().performClick()
        rule.runOnIdle {
            assertTrue("voice send remains an explicit action", voiceSent)
            assertTrue("text is not inserted automatically", !inserted)
            voiceSent = false
        }
        rule.onNodeWithText("To draft").performClick()
        rule.runOnIdle {
            assertTrue("the explicit text action inserts into draft", inserted)
            assertTrue("choosing draft never sends the audio", !voiceSent)
        }
    }

    @Test
    fun lockGestureUsesCurrentSessionStateAndReleaseDoesNotFinishIt() {
        val current = mutableStateOf(DictationUiState())
        val locked = mutableStateOf(false)
        var releasedWhileActive = false
        rule.setContent {
            BeyGramTheme {
                RecordingControlButton(
                    mode = com.beykus.beygram.data.media.ComposerRecordingMode.Voice,
                    active = current.value.isActive,
                    canceling = false,
                    enabled = true,
                    onTap = {},
                    onStart = { current.value = DictationUiState(phase = DictationPhase.Preparing) },
                    onAccessibleStart = {},
                    onCanceling = {},
                    onLock = {
                        if (current.value.isActive) {
                            locked.value = true
                            current.value = current.value.copy(phase = DictationPhase.Listening)
                        }
                    },
                    onRelease = { cancel ->
                        if (current.value.isActive && !cancel) releasedWhileActive = true
                    },
                    activeDescription = "Send voice message",
                    activeIcon = Icons.AutoMirrored.Rounded.Send,
                    activeEnabled = current.value.canSendVoice,
                )
            }
        }
        val lockTravel = with(rule.density) { 84.dp.toPx() }
        rule.onNodeWithTag("recording_control_button", useUnmergedTree = true).performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 20L)
            moveTo(Offset(center.x, center.y - lockTravel))
            advanceEventTime(20L)
            up()
        }
        rule.runOnIdle {
            assertEquals(DictationPhase.Listening, current.value.phase)
            assertTrue("lock callback sees session started earlier in this gesture", locked.value)
            assertTrue("release callback sees active session and does not drop it", releasedWhileActive)
        }
    }

    @Test
    fun ordinaryHoldReleasePausesForExplicitChoicesInsteadOfAutoSending() {
        val current = mutableStateOf(DictationUiState())
        val locked = mutableStateOf(false)
        var voiceSent = false
        rule.setContent {
            BeyGramTheme {
                RecordingControlButton(
                    mode = com.beykus.beygram.data.media.ComposerRecordingMode.Voice,
                    active = current.value.isActive,
                    canceling = false,
                    enabled = true,
                    onTap = {},
                    onStart = { current.value = DictationUiState(phase = DictationPhase.Listening) },
                    onAccessibleStart = {},
                    onCanceling = {},
                    onLock = { locked.value = true },
                    onRelease = { cancel ->
                        if (current.value.isActive && cancel) current.value = DictationUiState()
                        else if (current.value.isActive && !locked.value) {
                            locked.value = true
                            current.value = current.value.copy(phase = DictationPhase.Paused)
                        }
                    },
                )
            }
        }
        rule.onNodeWithTag("recording_control_button", useUnmergedTree = true).performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 20L)
            up()
        }
        rule.runOnIdle {
            assertEquals(DictationPhase.Paused, current.value.phase)
            assertTrue(locked.value)
            assertTrue("hold release keeps voice sending explicit", !voiceSent)
        }
    }

    @Test
    fun swipeCancelUsesTheActiveSessionStateAndCancelsInsteadOfSending() {
        val current = mutableStateOf(DictationUiState())
        var canceled = false
        var voiceSent = false
        rule.setContent {
            BeyGramTheme {
                RecordingControlButton(
                    mode = com.beykus.beygram.data.media.ComposerRecordingMode.Voice,
                    active = current.value.isActive,
                    canceling = false,
                    enabled = true,
                    onTap = { if (current.value.isActive) voiceSent = true },
                    onStart = { current.value = DictationUiState(phase = DictationPhase.Listening) },
                    onAccessibleStart = {},
                    onCanceling = {},
                    onLock = {},
                    onRelease = { cancel ->
                        if (current.value.isActive && cancel) {
                            canceled = true
                            current.value = DictationUiState()
                        }
                    },
                )
            }
        }
        val cancelTravel = with(rule.density) { 104.dp.toPx() }
        rule.onNodeWithTag("recording_control_button", useUnmergedTree = true).performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 20L)
            moveTo(Offset(center.x - cancelTravel, center.y))
            advanceEventTime(20L)
            up()
        }
        rule.runOnIdle {
            assertTrue(canceled)
            assertEquals(DictationPhase.Idle, current.value.phase)
            assertTrue("swipe cancel never sends voice", !voiceSent)
        }
    }

    @Test
    fun entryTransitionsInsideTheFieldAndCancelKeepsExistingDraft() {
        val current = mutableStateOf(DictationUiState())
        var draft = "Keep this typed draft"
        var voiceSent = false
        var fieldWithEntryHeight = 0
        var fieldBaselineHeight = 0
        rule.setContent {
            BeyGramTheme {
                Column(Modifier.width(320.dp)) {
                    // Production-shaped comparison: the existing reply strip and one-line text field are mounted
                    // identically; the dictation action lives beside the existing sticker action in the input row.
                    FormattingTextField(
                        value = draft,
                        entities = emptyList(),
                        onChange = { draft = it },
                        onEntitiesChange = {},
                        placeholder = "Message",
                        locked = false,
                        isError = false,
                        modifier = Modifier.fillMaxWidth().onGloballyPositioned { fieldWithEntryHeight = it.size.height },
                        header = {
                            ComposerDictationTransition(
                                ui = current.value,
                                onPause = { current.value = current.value.copy(phase = DictationPhase.Paused) },
                                onResume = { current.value = current.value.copy(phase = DictationPhase.Listening) },
                                onCancel = { current.value = DictationUiState() },
                                onSendVoice = { voiceSent = true },
                            )
                            ChatReplyHeaderStrip("Replying to Sam", "Original typed context", false, false) {}
                        },
                        trailingAction = {
                            Row {
                                DictationEntryAction(enabled = true) {
                                    current.value = DictationUiState(phase = DictationPhase.Listening)
                                }
                                com.beykus.beygram.ui.screens.chat.StickerPanelEntryButton(false, true) {}
                            }
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                    FormattingTextField(
                        value = draft,
                        entities = emptyList(),
                        onChange = { draft = it },
                        onEntitiesChange = {},
                        placeholder = "Message",
                        locked = false,
                        isError = false,
                        modifier = Modifier.fillMaxWidth().onGloballyPositioned { fieldBaselineHeight = it.size.height },
                        header = { ChatReplyHeaderStrip("Replying to Sam", "Original typed context", false, false) {} },
                        trailingAction = { com.beykus.beygram.ui.screens.chat.StickerPanelEntryButton(false, true) {} },
                    )
                }
            }
        }

        rule.waitForIdle()
        rule.onNodeWithTag("dictation_entry_action").assertIsDisplayed()
        rule.runOnIdle { assertEquals("idle dictation must not add a header row", fieldBaselineHeight, fieldWithEntryHeight) }
        rule.onNodeWithTag("dictation_entry_action").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Listening…").assertExists()
        rule.onNodeWithContentDescription("Cancel dictation").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("dictation_entry_action").assertIsDisplayed()
        rule.runOnIdle {
            assertTrue(draft == "Keep this typed draft")
            assertTrue("starting/canceling dictation must never send voice", !voiceSent)
        }
    }

    @Test
    fun activeSurfaceStaysVisibleUntilItsCollapseFinishes() {
        val current = mutableStateOf(DictationUiState(phase = DictationPhase.Listening, stableText = "kept text"))
        var voiceSent = false
        rule.mainClock.autoAdvance = false
        rule.setContent {
            BeyGramTheme {
                Column(Modifier.width(320.dp)) {
                    ComposerDictationTransition(
                        ui = current.value,
                        onPause = {},
                        onResume = {},
                        onCancel = { current.value = DictationUiState() },
                        onSendVoice = { voiceSent = true },
                    )
                    ChatReplyHeaderStrip("Replying to Sam", "Original typed context", false, false) {}
                }
            }
        }
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithText("Listening…").assertIsDisplayed()
        rule.runOnIdle { current.value = DictationUiState() }
        rule.mainClock.advanceTimeBy(16)
        rule.waitForIdle()
        rule.onNodeWithText("Listening…").assertExists()
        rule.onNodeWithText("Send voice message").performClick()
        rule.runOnIdle { assertTrue("outgoing controls cannot send twice", !voiceSent) }
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithText("Listening…").assertDoesNotExist()
    }

    @Test
    fun motionOffStartsAndCollapsesWithoutAnimation() {
        val current = mutableStateOf(DictationUiState())
        var instant = false
        rule.setContent {
            BeyGramTheme {
                CompositionLocalProvider(LocalSystemReducedMotion provides true) {
                    MotionExpandInstantProbe { instant = it }
                    ComposerDictationTransition(
                        ui = current.value,
                        onPause = {},
                        onResume = {},
                        onCancel = {},
                        onSendVoice = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.runOnIdle { assertTrue("Motion Off resolves the actual composer transition as instant", instant) }
        rule.runOnIdle { current.value = DictationUiState(phase = DictationPhase.Listening) }
        rule.waitForIdle()
        rule.onNodeWithText("Listening…").assertIsDisplayed()
        rule.runOnIdle { current.value = DictationUiState() }
        rule.waitForIdle()
        rule.onNodeWithText("Listening…").assertDoesNotExist()
    }
}

@androidx.compose.runtime.Composable
private fun MotionExpandInstantProbe(onRead: (Boolean) -> Unit) {
    val instant = rememberMotionSpec(MotionToken.MediaExpand).isInstant
    androidx.compose.runtime.SideEffect { onRead(instant) }
}
