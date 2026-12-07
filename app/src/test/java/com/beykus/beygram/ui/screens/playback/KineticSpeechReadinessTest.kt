package com.beykus.beygram.ui.screens.playback

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KineticSpeechReadinessTest {
    @Test
    fun cancellingModelDownloadKeepsTheSameExplicitDownloadAndGenerationChoice() = runTest {
        val state = KineticSpeechUi().apply {
            missingModelSize = 96L
            generateAfterDownload = true
        }
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            state.installModel { awaitCancellation() }
        }
        job.cancelAndJoin()

        assertEquals(96L, state.missingModelSize)
        assertTrue(state.generateAfterDownload)
        state.installModel { /* The second download completes. */ }
        assertNull(state.missingModelSize)
        assertFalse(state.downloading)
    }

    @Test
    fun compatibleModelMayOfferActionWhileInstalledStateLoads() {
        // Model metadata is synchronous; installation is checked by the composable afterwards.
        assertTrue(
            canOfferKineticSpeechAction(
                speechEnabled = true,
                analysisAllowed = true,
                durationMs = 1_000L,
                hasCompatibleModel = true,
            ),
        )
    }

    @Test
    fun noActionIsOfferedWhenModelMetadataIsMissing() {
        assertFalse(
            canOfferKineticSpeechAction(
                speechEnabled = true,
                analysisAllowed = true,
                durationMs = 1_000L,
                hasCompatibleModel = false,
            ),
        )
    }

    @Test
    fun policySettingsAndDurationStillTakePrecedence() {
        val ready = mapOf(
            "speech disabled" to canOfferKineticSpeechAction(false, true, 1_000L, true),
            "analysis denied" to canOfferKineticSpeechAction(true, false, 1_000L, true),
            "duration unknown" to canOfferKineticSpeechAction(true, true, 0L, true),
        )
        assertTrue(ready.values.all { !it })
    }
}
