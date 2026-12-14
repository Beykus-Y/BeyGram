package com.beykus.beygram.ui.screens.chat

import android.Manifest
import android.app.Application
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.playback.LocalPlaybackAccountId
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
        val fixture = setContent(registry)
        openCamera()

        compose.runOnIdle { assertEquals(listOf(Manifest.permission.CAMERA), registry.requests) }
        fixture.restoration.emulateSavedInstanceStateRestore()
        compose.runOnIdle {
            assertEquals(listOf(Manifest.permission.CAMERA), registry.requests)
            registry.deny()
        }
        compose.onNodeWithText("Open settings").assertExists()
    }

    @Test
    fun restoringAfterPermanentCameraDenialKeepsSettingsWithoutReprompting() {
        val registry = PermissionRegistry()
        val fixture = setContent(registry)
        openCamera()

        compose.runOnIdle { registry.deny() }
        compose.onNodeWithText("Open settings").assertExists()
        fixture.restoration.emulateSavedInstanceStateRestore()

        compose.onNodeWithText("Open settings").assertExists()
        compose.onNodeWithText("Allow").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf(Manifest.permission.CAMERA), registry.requests) }
    }

    @Test
    fun openCameraWithoutPermissionRecoveryDoesNotReopen() {
        val registry = PermissionRegistry()
        val fixture = setContent(registry)
        openCamera()
        compose.runOnIdle {
            // Complete the permission UI phase without enabling camera hardware in this fixture.
            fixture.attachment.updateCameraPermissionRecovery(null)
            assertTrue(fixture.attachment.cameraOpen)
        }
        fixture.restoration.emulateSavedInstanceStateRestore()
        compose.runOnIdle {
            assertFalse(fixture.attachment.cameraOpen)
            assertEquals(1, registry.requests.size)
        }
    }

    @Test
    fun restoredPendingPermissionDoesNotOpenForAnotherChat() =
        assertDifferentOwnerDoesNotRecover { chatId = 24L }

    @Test
    fun restoredPendingPermissionDoesNotOpenForAnotherAccount() =
        assertDifferentOwnerDoesNotRecover { accountId = "test-account-b" }

    private fun assertDifferentOwnerDoesNotRecover(changeOwner: Fixture.() -> Unit) {
        val registry = PermissionRegistry()
        val fixture = setContent(registry)
        openCamera()
        compose.runOnIdle { fixture.changeOwner() }
        // IDs are deliberately ordinary fixture fields so the old composition's state is
        // saved before the restored composition is mounted for the other owner.
        fixture.restoration.emulateSavedInstanceStateRestore()
        compose.runOnIdle {
            assertFalse(fixture.attachment.cameraOpen)
            assertEquals(1, registry.requests.size)
        }
    }

    private fun openCamera() = compose.onNodeWithText("Open camera for test").performClick()

    private class Fixture(val restoration: StateRestorationTester) {
        var chatId = 42L
        var accountId = "test-account-a"
        lateinit var attachment: AttachmentState
    }

    private fun setContent(registry: PermissionRegistry): Fixture {
        shadowOf(ApplicationProvider.getApplicationContext<Application>()).denyPermissions(Manifest.permission.CAMERA)
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = registry
        }
        return Fixture(StateRestorationTester(compose)).also { fixture ->
            fixture.restoration.setContent {
                CompositionLocalProvider(
                    LocalActivityResultRegistryOwner provides owner,
                    LocalPlaybackAccountId provides fixture.accountId,
                ) {
                    BeyGramTheme(darkTheme = true) {
                        val attachment = rememberAttachmentState(
                            chatId = fixture.chatId,
                            sendMedia = { _, _, _, _ -> Result.success(Unit) },
                            sendSticker = { _, _ -> Result.success(Unit) },
                            sendExtra = { _, _ -> Result.success(Unit) },
                        )
                        SideEffect { fixture.attachment = attachment }
                        Button(onClick = attachment::openCamera) { Text("Open camera for test") }
                        AttachmentMediaHost(attachment)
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
