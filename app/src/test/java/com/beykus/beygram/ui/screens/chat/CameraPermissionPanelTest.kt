package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class CameraPermissionPanelTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun permanentlyDeniedCameraOffersAppSettings() {
        var settingsRequests = 0
        var permissionRequests = 0
        compose.setContent {
            BeyGramTheme(darkTheme = true) {
                CameraPermissionPanel(
                    error = null,
                    settingsRequired = true,
                    onRequest = { permissionRequests++ },
                    onOpenSettings = { settingsRequests++ },
                    onClose = {}
                )
            }
        }

        compose.onNodeWithText("Open settings").assertExists().assertHasClickAction().performClick()
        compose.onNodeWithText("Allow").assertDoesNotExist()
        compose.onNodeWithText("Allow camera access in the BeyGram app settings.").assertExists()
        assertEquals(1, settingsRequests)
        assertEquals(0, permissionRequests)
    }

    @Test
    fun deniableCameraStillOffersThePermissionRequest() {
        var settingsRequests = 0
        var permissionRequests = 0
        compose.setContent {
            BeyGramTheme(darkTheme = false) {
                CameraPermissionPanel(
                    error = "Camera access was not granted",
                    settingsRequired = false,
                    onRequest = { permissionRequests++ },
                    onOpenSettings = { settingsRequests++ },
                    onClose = {}
                )
            }
        }

        compose.onNodeWithText("Allow").assertExists().assertHasClickAction().performClick()
        compose.onNodeWithText("Open settings").assertDoesNotExist()
        compose.onNodeWithText("Camera access was not granted").assertExists()
        assertEquals(1, permissionRequests)
        assertEquals(0, settingsRequests)
    }
}
