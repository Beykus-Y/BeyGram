package com.beykus.beygram.ui.screens.chat

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraPermissionRecoveryTest {
    @Test
    fun grantedCameraNeverOffersSettings() {
        assertFalse(cameraPermissionNeedsSettings(granted = true, showRationale = false))
        assertFalse(cameraPermissionNeedsSettings(granted = true, showRationale = true))
    }

    @Test
    fun denialThatCanShowTheDialogAgainKeepsTheRequestAction() {
        assertFalse(cameraPermissionNeedsSettings(granted = false, showRationale = true))
    }

    @Test
    fun permanentDenialOpensAppSettingsInsteadOfASilentNoOpRequest() {
        assertTrue(cameraPermissionNeedsSettings(granted = false, showRationale = false))
    }
}
