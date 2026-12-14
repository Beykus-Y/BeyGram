package com.beykus.beygram.ui.screens.chat

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.R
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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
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
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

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
    fun releasingTheHoldDuringPreparationWaitsForPolicyBeforeUnpausingPcm() = runBlocking {
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.Unconfined)
        val preparationStarted = CompletableDeferred<Unit>()
        val releasePreparation = CompletableDeferred<Unit>()
        val observeGate = CompletableDeferred<() -> Boolean>()
        val captured = CompletableDeferred<Unit>()
        val gateStateWhileApplyingPolicy = mutableListOf<Boolean>()
        val captureCount = AtomicInteger()
        var cancelInsidePolicy = false
        lateinit var isPcmPaused: () -> Boolean
        lateinit var session: DictationSession
        session = session(scope, capture = { raw, paused, finished, _, _ ->
            captureCount.incrementAndGet()
            observeGate.complete(paused)
            while (paused() && !finished()) delay(5)
            if (!finished()) {
                raw.writeBytes(byteArrayOf(1, 2))
                captured.complete(Unit)
            }
            while (!finished()) delay(5)
            4_800
        }, prepareDirectory = { cacheDirectory ->
            preparationStarted.complete(Unit)
            releasePreparation.await()
            java.nio.file.Files.createTempDirectory(cacheDirectory.toPath(), "dictation-test-").toFile()
        }, onRecording = { active ->
            if (active) {
                gateStateWhileApplyingPolicy += isPcmPaused()
                if (cancelInsidePolicy) session.cancel()
                else if (gateStateWhileApplyingPolicy.size == 1) session.resume() // Reentry must not apply twice.
            }
        })

        session.startVoiceNote()
        try {
            withTimeout(2_000) { preparationStarted.await() }
            assertEquals(DictationPhase.Preparing, session.ui.value.phase)
            session.pause()
            releasePreparation.complete(Unit)
            awaitPhase(session, DictationPhase.Paused)
            isPcmPaused = withTimeout(2_000) { observeGate.await() }
            assertTrue("release during preparation is remembered before mic read", isPcmPaused())
            assertFalse(captured.isCompleted)

            session.resume()
            assertEquals(listOf(true), gateStateWhileApplyingPolicy)
            withTimeout(2_000) { captured.await() }
            assertEquals(1, captureCount.get())

            session.pause()
            cancelInsidePolicy = true
            session.resume()
            assertEquals(listOf(true, true), gateStateWhileApplyingPolicy)
            assertEquals(DictationPhase.Idle, session.ui.value.phase)
        } finally {
            releasePreparation.complete(Unit)
            session.dispose()
            job.cancelAndJoin()
        }
    }



    @Test
    fun failedResumePolicyAndRollbackKeepPcmPausedAndTheNextTapReappliesPolicy() = runBlocking {
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.Unconfined)
        val preparationStarted = CompletableDeferred<Unit>()
        val releasePreparation = CompletableDeferred<Unit>()
        val observeGate = CompletableDeferred<() -> Boolean>()
        val firstPcm = CompletableDeferred<Unit>()
        val gateStateWhileApplyingPolicy = mutableListOf<Boolean>()
        val transitions = mutableListOf<Boolean>()
        lateinit var isPcmPaused: () -> Boolean
        var applyCount = 0
        val dictation = session(scope, capture = { _, paused, finished, _, _ ->
            observeGate.complete(paused)
            while (paused() && !finished()) delay(5)
            if (!finished()) firstPcm.complete(Unit)
            awaitCancellation()
        }, prepareDirectory = { cacheDirectory ->
            preparationStarted.complete(Unit)
            releasePreparation.await()
            java.nio.file.Files.createTempDirectory(cacheDirectory.toPath(), "dictation-test-").toFile()
        }, onRecording = { active ->
            transitions += active
            if (active) {
                gateStateWhileApplyingPolicy += isPcmPaused()
                if (++applyCount == 1) error("synthetic partial policy application failure")
            } else if (applyCount == 1) {
                error("synthetic rollback failure")
            }
        })

        try {
            dictation.startVoiceNote()
            withTimeout(2_000) { preparationStarted.await() }
            dictation.pause()
            releasePreparation.complete(Unit)
            isPcmPaused = withTimeout(2_000) { observeGate.await() }

            dictation.resume()
            assertEquals(DictationPhase.Paused, dictation.ui.value.phase)
            assertTrue(isPcmPaused())
            assertFalse(firstPcm.isCompleted)
            assertEquals(listOf(true, false), transitions)

            dictation.resume()
            assertEquals(listOf(true, true), gateStateWhileApplyingPolicy)
            assertEquals(listOf(true, false, true), transitions)
            withTimeout(2_000) { firstPcm.await() }
            assertEquals(DictationPhase.Listening, dictation.ui.value.phase)
            dictation.cancel()
            assertEquals(listOf(true, false, true, false), transitions)
        } finally {
            releasePreparation.complete(Unit)
            dictation.dispose()
            job.cancelAndJoin()
        }
    }

    @Test
    fun initialPolicyFailureDoesNotReachThePcmCapture() = runBlocking {
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.Unconfined)
        val captures = AtomicInteger()
        val dictation = session(scope, capture = { _, _, _, _, _ ->
            captures.incrementAndGet()
            0
        }, onRecording = { active ->
            if (active) error("synthetic start policy failure")
        })
        try {
            dictation.startVoiceNote()
            awaitPhase(dictation, DictationPhase.Failed)
            assertEquals(R.string.voice_recorder_start_failed, dictation.ui.value.failure)
            assertEquals(0, captures.get())
        } finally {
            dictation.dispose()
            job.cancelAndJoin()
        }
    }

    @Test
    fun cancelledReadCannotClearTheNextTakesRecordingPolicyWhenItFinallyExits() = runBlocking {
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.Unconfined)
        val firstReadStarted = CompletableDeferred<Unit>()
        val unblockFirstRead = CompletableDeferred<Unit>()
        val secondPreparing = CompletableDeferred<Unit>()
        val releaseSecondPreparation = CompletableDeferred<Unit>()
        val secondReadGate = CompletableDeferred<() -> Boolean>()
        val attempts = AtomicInteger()
        val preparations = AtomicInteger()
        val policy = CopyOnWriteArrayList<Boolean>()
        val session = session(scope, capture = { _, paused, _, _, _ ->
            if (attempts.incrementAndGet() == 1) {
                withContext(NonCancellable) {
                    firstReadStarted.complete(Unit)
                    unblockFirstRead.await()
                }
                0
            } else {
                secondReadGate.complete(paused)
                awaitCancellation()
            }
        }, prepareDirectory = { cacheDirectory ->
            if (preparations.incrementAndGet() == 2) {
                secondPreparing.complete(Unit)
                releaseSecondPreparation.await()
            }
            java.nio.file.Files.createTempDirectory(cacheDirectory.toPath(), "dictation-test-").toFile()
        }, onRecording = { policy += it })

        try {
            session.startVoiceNote()
            withTimeout(2_000) { firstReadStarted.await() }
            val oldCapture = job.children.single()
            assertEquals(listOf(true), policy.toList())
            session.cancel()
            assertEquals(listOf(true, false), policy.toList())

            session.startVoiceNote()
            withTimeout(2_000) { secondPreparing.await() }
            session.pause()
            releaseSecondPreparation.complete(Unit)
            val gate = withTimeout(2_000) { secondReadGate.await() }
            assertTrue(gate())
            session.resume()
            assertFalse(gate())
            assertEquals(listOf(true, false, true), policy.toList())

            unblockFirstRead.complete(Unit)
            withTimeout(2_000) { oldCapture.join() }
            assertEquals("stale finally must not clear the new owner", listOf(true, false, true), policy.toList())
            assertEquals(DictationPhase.Listening, session.ui.value.phase)
            session.cancel()
            assertEquals(listOf(true, false, true, false), policy.toList())
        } finally {
            unblockFirstRead.complete(Unit)
            releaseSecondPreparation.complete(Unit)
            session.dispose()
            job.cancelAndJoin()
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
    fun explicitVoiceSendAfterCancelWaitsForPreviousEncoderAndHandsOffOnlyTheNewAudio() = runBlocking {
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.Unconfined)
        val captured = List(2) { CompletableDeferred<Unit>() }
        val finishCapture = List(2) { CompletableDeferred<Unit>() }
        val firstEncoderStarted = CompletableDeferred<File>()
        val releaseFirstEncoder = CompletableDeferred<Unit>()
        val outgoing = CompletableDeferred<OutgoingMedia>()
        val captureIndex = AtomicInteger()
        val encoderCount = AtomicInteger()
        val handoffCount = AtomicInteger()
        val session = DictationSession(
            context, scope, SpeechService.get(context), language,
            canCapture = { true },
            onRecording = {},
            onText = { false },
            onVoice = { handoffCount.incrementAndGet(); outgoing.complete(it) },
            captureAudio = { raw, _, finished, _, _ ->
                val index = captureIndex.getAndIncrement()
                raw.writeBytes(byteArrayOf((index + 1).toByte(), 0))
                captured[index].complete(Unit)
                finishCapture[index].await()
                check(finished())
                4_800
            },
            recognizeAudio = { SpeechTranscript("en", listOf(SpeechWord("Example", 0, 100, false))) },
            encodeAudio = { raw, target ->
                target.writeBytes(raw.readBytes())
                if (encoderCount.incrementAndGet() == 1) {
                    // Simulate a codec call that cannot return immediately on coroutine cancellation.
                    withContext(NonCancellable) {
                        firstEncoderStarted.complete(target)
                        releaseFirstEncoder.await()
                    }
                }
            },
        )
        var abandonedUpload: File? = null
        var sentUpload: File? = null
        try {
            session.startVoiceNote()
            withTimeout(2_000) { captured[0].await() }
            session.sendVoice()
            finishCapture[0].complete(Unit)
            abandonedUpload = withTimeout(2_000) { firstEncoderStarted.await() }
            session.cancel()

            session.startVoiceNote()
            withTimeout(2_000) { captured[1].await() }
            session.finish()
            finishCapture[1].complete(Unit)
            awaitPhase(session, DictationPhase.Reviewing)
            session.sendVoice()

            assertEquals("a previous cancelled encoder must not swallow a new explicit send",
                DictationPhase.Finalizing, session.ui.value.phase)
            assertTrue(session.ui.value.sendingVoice)
            assertEquals(1, encoderCount.get())
            assertEquals(0, handoffCount.get())
            releaseFirstEncoder.complete(Unit)

            sentUpload = File(withTimeout(2_000) { outgoing.await() }.path)
            awaitPhase(session, DictationPhase.Idle)
            assertEquals(listOf<Byte>(2, 0), sentUpload.readBytes().toList())
            assertEquals(2, encoderCount.get())
            assertEquals(1, handoffCount.get())
        } finally {
            releaseFirstEncoder.complete(Unit)
            session.dispose()
            job.cancelAndJoin()
            sentUpload?.parentFile?.deleteRecursively()
        }
        assertFalse("a cancelled voice must not retain an encoded upload", checkNotNull(abandonedUpload).exists())
    }


    @Test
    fun firstVisibleVoiceRetryWorksAfterRejectedUploadCleanup() = runBlocking {
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.Unconfined)
        val captured = CompletableDeferred<File>()
        val finishCapture = CompletableDeferred<Unit>()
        val cleanupStarted = CompletableDeferred<File>()
        val releaseCleanup = CompletableDeferred<Unit>()
        val outgoing = CompletableDeferred<OutgoingMedia>()
        val handoffChecks = AtomicInteger()
        val handoffs = AtomicInteger()
        val session = DictationSession(
            context, scope, SpeechService.get(context), language,
            canCapture = { true },
            onRecording = {},
            onText = { false },
            onVoice = { handoffs.incrementAndGet(); outgoing.complete(it) },
            canHandOffVoice = { handoffChecks.incrementAndGet() > 1 },
            captureAudio = { raw, _, finished, _, _ ->
                raw.writeBytes(byteArrayOf(3, 0))
                captured.complete(raw)
                finishCapture.await()
                check(finished())
                4_800
            },
            recognizeAudio = { SpeechTranscript("en", listOf(SpeechWord("Example", 0, 100, false))) },
            encodeAudio = { raw, target -> target.writeBytes(raw.readBytes()) },
            deleteUnsentUpload = { directory ->
                cleanupStarted.complete(directory)
                releaseCleanup.await()
                directory.deleteRecursively()
            },
        )
        var sentUpload: File? = null
        try {
            session.startVoiceNote()
            val raw = withTimeout(2_000) { captured.await() }
            session.finish()
            finishCapture.complete(Unit)
            awaitPhase(session, DictationPhase.Reviewing)
            session.editReviewedText("Keep this")
            session.sendVoice()

            val rejectedUpload = withTimeout(2_000) { cleanupStarted.await() }
            assertTrue(rejectedUpload.isDirectory)
            assertTrue(raw.isFile)
            assertEquals(0, handoffs.get())
            assertEquals(DictationPhase.Finalizing, session.ui.value.phase)
            assertFalse("retry must not be exposed while the prior job still owns cleanup",
                session.ui.value.canSendVoice)
            releaseCleanup.complete(Unit)

            awaitPhase(session, DictationPhase.Reviewing)
            assertFalse(rejectedUpload.exists())
            assertEquals(R.string.bg_speech_draft_target_changed, session.ui.value.failure)
            assertEquals("Keep this", session.ui.value.reviewedText)
            assertTrue(session.ui.value.canSendVoice)
            session.sendVoice()

            sentUpload = File(withTimeout(2_000) { outgoing.await() }.path)
            awaitPhase(session, DictationPhase.Idle)
            assertEquals(listOf<Byte>(3, 0), sentUpload.readBytes().toList())
            assertEquals(2, handoffChecks.get())
            assertEquals(1, handoffs.get())
            withTimeout(2_000) { while (raw.exists()) delay(5) }
        } finally {
            releaseCleanup.complete(Unit)
            session.dispose()
            job.cancelAndJoin()
            sentUpload?.parentFile?.deleteRecursively()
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
        onRecording: (Boolean) -> Unit = {},
    ) = DictationSession(
        context = context,
        scope = scope,
        service = SpeechService.get(context),
        language = language,
        canCapture = { true },
        onRecording = onRecording,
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
