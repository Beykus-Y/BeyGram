package com.beykus.beygram.ui.screens.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KineticSpeechReadinessTest {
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
