package com.beykus.beygram.ui.screens.chat

import android.Manifest
import android.app.Application
import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.R
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LocationPermissionRecoveryTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun approximateAccessAndDismissalAreNotShownAsPermissionDenial() {
        val fine = Manifest.permission.ACCESS_FINE_LOCATION
        val coarse = Manifest.permission.ACCESS_COARSE_LOCATION
        assertEquals(LocationPermissionOutcome.Denied, locationPermissionOutcome(mapOf(fine to false, coarse to false)))
        assertEquals(LocationPermissionOutcome.Granted, locationPermissionOutcome(mapOf(fine to false, coarse to true)))
        assertEquals(LocationPermissionOutcome.Cancelled, locationPermissionOutcome(emptyMap()))
    }

    @Test
    fun denialOffersSettingsAndSeparatelyLetsTheUserContinueWithoutLocation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val actions = mutableListOf<String>()
        compose.setContent {
            BeyGramTheme {
                LocationPermissionRecoveryDialog(
                    onDismiss = { actions += "dismiss" },
                    onOpenSettings = { actions += "settings" },
                )
            }
        }

        compose.onNodeWithText(context.getString(R.string.chat_location_permission_denied)).assertExists()
        compose.onNodeWithText(context.getString(R.string.common_cancel)).performClick()
        compose.onNodeWithText(context.getString(R.string.camera_permission_settings_action)).performClick()
        compose.runOnIdle { assertEquals(listOf("dismiss", "settings"), actions) }
    }
}
