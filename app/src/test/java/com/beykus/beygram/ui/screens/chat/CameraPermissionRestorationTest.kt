package com.beykus.beygram.ui.screens.chat

import android.Manifest
import android.app.Application
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class CameraPermissionRestorationTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun restoringWhileAwaitingTheCameraResultDoesNotLaunchADuplicate() {
        val registry = PermissionRegistry()
        val restoration = setContent(registry)

        compose.runOnIdle { assertEquals(listOf(Manifest.permission.CAMERA), registry.requests) }
        restoration.emulateSavedInstanceStateRestore()
        compose.runOnIdle {
            assertEquals(listOf(Manifest.permission.CAMERA), registry.requests)
            registry.deny()
        }
        compose.onNodeWithText("Open settings").assertExists()
    }

    @Test
    fun restoringAfterPermanentCameraDenialKeepsSettingsWithoutReprompting() {
        val registry = PermissionRegistry()
        val restoration = setContent(registry)

        compose.runOnIdle { registry.deny() }
        compose.onNodeWithText("Open settings").assertExists()
        restoration.emulateSavedInstanceStateRestore()

        compose.onNodeWithText("Open settings").assertExists()
        compose.onNodeWithText("Allow").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf(Manifest.permission.CAMERA), registry.requests) }
    }

    private fun setContent(registry: PermissionRegistry): StateRestorationTester {
        shadowOf(ApplicationProvider.getApplicationContext<Application>()).denyPermissions(Manifest.permission.CAMERA)
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = registry
        }
        return StateRestorationTester(compose).also { restoration ->
            restoration.setContent {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                    BeyGramTheme(darkTheme = true) {
                        CameraCaptureScreen(onClose = {}, onPhoto = {}, onVideo = { _, _ -> })
                    }
                }
            }
        }
    }

    private class PermissionRegistry : ActivityResultRegistry() {
        val requests = mutableListOf<String>()
        private var requestCode: Int? = null

        override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?,
        ) {
            this.requestCode = requestCode
            requests += input as String
        }

        fun deny() {
            check(dispatchResult(checkNotNull(requestCode), false))
        }
    }
}
