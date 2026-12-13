package com.beykus.beygram.ui.screens.chat

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.data.speech.SpeechLanguage
import com.beykus.beygram.data.speech.SpeechPcm
import com.beykus.beygram.data.speech.SpeechService
import com.beykus.beygram.data.speech.SpeechTranscript
import com.beykus.beygram.data.speech.SpeechWord
import com.beykus.beygram.data.speech.VOICE_NOTE_MIME_TYPE
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.OutgoingMedia
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DictationSharedPcmSessionTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val language = SpeechLanguage(modelId = "missing-test-model", code = "en")

    @Test
    fun cancelStopsTheOnlyCaptureAndLeavesTheExistingDraftUntouched() = runBlocking {
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.Unconfined)
        var draft = "existing draft"
        var textCommits = 0
        var captureCount = 0
        val session = session(scope, capture = { raw, _, finished, _, onPcm ->
            captureCount++
            raw.writeBytes(byteArrayOf(1, 2))
            onPcm(SpeechPcm(floatArrayOf(0.1f)), 100)
            while (!finished()) delay(5)
            4_800
        }, onText = { textCommits++; draft = it })

        session.startVoiceNote()
        awaitPhase(session, DictationPhase.Listening)
        withTimeout(2_000) { while (captureCount == 0) delay(5) }
        session.cancel()
        delay(20)

        assertEquals("existing draft", draft)
        assertEquals(0, textCommits)
        assertEquals(1, captureCount)
        assertEquals(DictationPhase.Idle, session.ui.value.phase)
        job.cancel()
    }

    @Test
    fun releasingTheHoldDuringPreparationStartsCapturePausedUntilExplicitResume() = runBlocking {
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.Unconfined)
        val preparationStarted = CompletableDeferred<Unit>()
        val releasePreparation = CompletableDeferred<Unit>()
        var captureCount = 0
        var startedWhilePaused = false
        var resumed = false
        val session = session(scope, capture = { raw, paused, finished, _, _ ->
            captureCount++
            startedWhilePaused = paused()
            while (paused() && !finished()) delay(5)
            resumed = !paused()
            raw.writeBytes(byteArrayOf(1, 2))
            while (!finished()) delay(5)
            4_800
        }, prepareDirectory = { cacheDirectory ->
            preparationStarted.complete(Unit)
            releasePreparation.await()
            java.nio.file.Files.createTempDirectory(cacheDirectory.toPath(), "dictation-test-").toFile()
        })

        session.startVoiceNote()
        try {
            withTimeout(2_000) { preparationStarted.await() }
            assertEquals(DictationPhase.Preparing, session.ui.value.phase)
            session.pause()
            releasePreparation.complete(Unit)
            awaitPhase(session, DictationPhase.Paused)
            withTimeout(2_000) { while (captureCount == 0) delay(5) }
            assertTrue("release during preparation is remembered before mic read", startedWhilePaused)
            assertEquals(false, resumed)
            session.resume()
            withTimeout(2_000) { while (!resumed) delay(5) }
            assertEquals(1, captureCount)
        } finally {
            releasePreparation.complete(Unit)
            session.dispose()
            job.cancel()
        }
    }

    @Test
    fun unavailableTinyAsrStillEncodesTheSamePcmCaptureAsAStandardVoiceNote() = runBlocking {
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.Unconfined)
        var draft = "keep me"
        var textCommits = 0
        var captureCount = 0
        var outgoing: OutgoingMedia? = null
        val session = session(
            scope = scope,
            capture = { raw, _, finished, _, onPcm ->
                captureCount++
                raw.writeBytes(byteArrayOf(1, 2, 3, 4))
                onPcm(SpeechPcm(floatArrayOf(0.1f, 0.2f)), 100)
                while (!finished()) delay(5)
                4_800
            },
            encode = { _, target ->
                checkNotNull(target.parentFile).mkdirs()
                target.writeBytes(byteArrayOf(79, 103, 103, 83))
            },
            onText = { textCommits++; draft = it },
            onVoice = { outgoing = it },
        )

        session.startVoiceNote()
        awaitPhase(session, DictationPhase.Listening)
        withTimeout(2_000) { while (captureCount == 0) delay(5) }
        session.finish()
        awaitPhase(session, DictationPhase.Failed)
        assertTrue(session.ui.value.hasVoice)
        assertTrue(session.ui.value.canSendVoice)
        session.sendVoice()
        withTimeout(2_000) { while (outgoing == null) delay(5) }

        assertEquals(1, captureCount)
        assertEquals("keep me", draft)
        assertEquals(0, textCommits)
        assertNotNull(outgoing)
        assertEquals(VOICE_NOTE_MIME_TYPE, outgoing?.mimeType)
        assertEquals(MediaKind.Voice, outgoing?.kind)
        assertTrue(File(checkNotNull(outgoing).path).isFile)
        session.dispose()
        job.cancel()
    }

    @Test
    fun pcmInitializationFailureFallsBackBeforeAnyAudioWasCaptured() = runBlocking {
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.Unconfined)
        var captureCount = 0
        var fallbackCount = 0
        val session = DictationSession(
            context = context,
            scope = scope,
            service = SpeechService.get(context),
            language = language,
            canCapture = { true },
            onRecording = {},
            onText = { false },
            onVoice = {},
            onCaptureUnavailable = { fallbackCount++ },
            captureAudio = { _, _, _, _, _ ->
                captureCount++
                error("simulated AudioRecord initialization failure")
            },
        )

        session.startVoiceNote()
        withTimeout(2_000) { while (fallbackCount == 0) delay(5) }

        assertEquals(1, captureCount)
        assertEquals(1, fallbackCount)
        assertEquals(DictationPhase.Idle, session.ui.value.phase)
        session.dispose()
        job.cancel()
    }

    @Test
    fun reviewKeepsEditedTextAndRawAudioUntilAnExplicitChoiceIsAccepted() = runBlocking {
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.Unconfined)
        val rawPath = CompletableDeferred<File>()
        var canAccept = false
        var committedText: String? = null
        var textInsertions = 0
        var voiceHandoffs = 0
        val session = DictationSession(
            context, scope, SpeechService.get(context), language,
            canCapture = { true },
            onRecording = {},
            onText = {
                textInsertions++
                if (canAccept) { committedText = it; true } else false
            },
            onVoice = { voiceHandoffs++ },
            canHandOffVoice = { false },
            captureAudio = { raw, _, finished, _, _ ->
                raw.writeBytes(byteArrayOf(1, 2, 3, 4))
                rawPath.complete(raw)
                while (!finished()) delay(5)
                4_800
            },
            recognizeAudio = { SpeechTranscript("en", listOf(SpeechWord("Example", 0, 100, false))) },
            encodeAudio = { _, target -> target.writeBytes(byteArrayOf(1)) },
        )
        try {
            session.startPreparedCapture()
            val raw = withTimeout(2_000) { rawPath.await() }
            assertTrue(session.ui.value.handsFree)
            session.pause()
            assertEquals(DictationPhase.Paused, session.ui.value.phase)
            session.finish()
            awaitPhase(session, DictationPhase.Reviewing)
            assertEquals("Example", session.ui.value.reviewedText)
            assertEquals(null, committedText)

            session.editReviewedText("Corrected")
            assertFalse(session.acceptReviewedText())
            assertEquals(1, textInsertions)
            assertEquals("Corrected", session.ui.value.reviewedText)
            assertTrue(raw.isFile)
            session.sendVoice()
            awaitPhase(session, DictationPhase.Reviewing)
            assertEquals(0, voiceHandoffs)
            assertEquals("Corrected", session.ui.value.reviewedText)
            assertTrue(raw.isFile)

            canAccept = true
            assertTrue(session.acceptReviewedText())
            assertEquals("Corrected", committedText)
            assertEquals(DictationPhase.Idle, session.ui.value.phase)
            assertFalse(raw.exists())
        } finally {
            session.dispose()
            job.cancel()
        }
    }

    @Test
    fun explicitDictationWithUnavailableModelShowsSetupBeforeRequestingMicrophone() = runBlocking {
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.Unconfined)
        var microphoneRequests = 0
        var captures = 0
        val session = session(scope, capture = { _, _, _, _, _ -> captures++; 0 })
        try {
            session.start(onReady = { microphoneRequests++ })
            withTimeout(2_000) { while (session.setup.value == null) delay(5) }
            assertEquals(0, microphoneRequests)
            assertEquals(0, captures)
            assertEquals(DictationPhase.Idle, session.ui.value.phase)
        } finally {
            session.dispose()
            job.cancel()
        }
    }

    private fun session(
        scope: CoroutineScope,
        capture: suspend (File, () -> Boolean, () -> Boolean, () -> Boolean, (SpeechPcm, Long) -> Unit) -> Int,
        encode: suspend (File, File) -> Unit = { _, target -> target.writeBytes(byteArrayOf(1)) },
        onText: (String) -> Unit = {},
        onVoice: (OutgoingMedia) -> Unit = {},
        prepareDirectory: suspend (File) -> File = { cacheDirectory ->
            kotlinx.coroutines.withContext(Dispatchers.IO) {
                java.nio.file.Files.createTempDirectory(cacheDirectory.toPath(), "dictation-test-").toFile()
            }
        },
    ) = DictationSession(
        context = context,
        scope = scope,
        service = SpeechService.get(context),
        language = language,
        canCapture = { true },
        onRecording = {},
        onText = { text -> onText(text); true },
        onVoice = onVoice,
        captureAudio = capture,
        encodeAudio = encode,
        prepareCaptureDirectory = prepareDirectory,
    )

    private suspend fun awaitPhase(session: DictationSession, phase: DictationPhase) {
        withTimeout(2_000) { while (session.ui.value.phase != phase) delay(5) }
    }
}
