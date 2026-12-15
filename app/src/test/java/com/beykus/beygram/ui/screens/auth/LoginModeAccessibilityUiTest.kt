package com.beykus.beygram.ui.screens.auth

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.AuthState
import com.beykus.beygram.domain.model.TelegramConnectionState
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = com.beykus.beygram.BeyGramApplication::class, qualifiers = "ru-w360dp-h720dp-xhdpi")
class LoginModeAccessibilityUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun asynchronousQrFailureIsAnnouncedAndCanBeRetried() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val state = mutableStateOf<AuthState>(AuthState.WaitingForPhone)
        var requests = 0
        compose.setContent {
            BeyGramTheme {
                LoginPhoneScreen(
                    authState = state.value,
                    connectionState = TelegramConnectionState.Connected,
                    onBack = {},
                    onContinue = { error("QR retry must not submit a phone number") },
                    onReconnect = {},
                    onProxySettings = {},
                    onQrLogin = { requests++; state.value = AuthState.Loading },
                    onCancelQrLogin = {},
                )
            }
        }

        val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        val qr = compose.onNode(button and hasText(context.getString(R.string.auth_phone_mode_qr)))
        qr.performClick().assertIsSelected()
        compose.onNodeWithText(context.getString(R.string.auth_qr_requesting)).assertExists()

        compose.runOnIdle { state.value = AuthState.ConnectionTimeout }
        compose.onNodeWithText(context.getString(R.string.auth_qr_timeout))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
        compose.onNodeWithText(context.getString(R.string.auth_qr_retry)).performClick()
        compose.runOnIdle { assertEquals(2, requests) }
        compose.onNodeWithText(context.getString(R.string.auth_qr_requesting)).assertExists()
    }

    @Test
    fun selectedModeChangesOnQrEntryAndReturnsOnBack() {
        val actions = mutableListOf<String>()
        val context = ApplicationProvider.getApplicationContext<Context>()
        compose.setContent {
            BeyGramTheme {
                LoginPhoneScreen(
                    authState = AuthState.WaitingForPhone,
                    connectionState = TelegramConnectionState.Connected,
                    onBack = { actions += "leave" },
                    onContinue = { error("Selecting a mode must not submit login") },
                    onReconnect = {},
                    onProxySettings = {},
                    onQrLogin = { actions += "qr" },
                    onCancelQrLogin = { actions += "cancelQr" },
                )
            }
        }

        val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        val phone = compose.onNode(button and hasText(context.getString(R.string.auth_phone_mode_phone)))
        val qr = compose.onNode(button and hasText(context.getString(R.string.auth_phone_mode_qr)))
        phone.assertIsSelected()
        qr.assertIsNotSelected().performClick()
        qr.assertIsSelected()
        phone.assertIsNotSelected()

        compose.onNodeWithContentDescription(context.getString(R.string.common_back)).performClick()
        phone.assertIsSelected()
        qr.assertIsNotSelected()
        compose.runOnIdle { assertEquals(listOf("qr", "cancelQr"), actions) }
    }
}
