package com.beykus.beygram.ui.screens.auth

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNode
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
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
class LoginImeActionsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun phoneDoneSubmitsNormalizedPhone() {
        val submitted = mutableListOf<String>()
        compose.setContent {
            BeyGramTheme {
                LoginPhoneScreen(
                    authState = AuthState.WaitingForPhone,
                    connectionState = TelegramConnectionState.Connected,
                    onBack = {},
                    onContinue = submitted::add,
                    onReconnect = {},
                    onProxySettings = {},
                    onQrLogin = {},
                    onCancelQrLogin = {}
                )
            }
        }

        compose.onNode(hasSetTextAction()).performTextClearance().performTextInput("8 999 123-45-67")
        compose.onNode(hasSetTextAction()).performImeAction()
        compose.runOnIdle { assertEquals(listOf("+89991234567"), submitted) }
    }

    @Test
    fun phoneDoneDoesNotSubmitWhenIncomplete() {
        val submitted = mutableListOf<String>()
        compose.setContent {
            BeyGramTheme {
                LoginPhoneScreen(
                    authState = AuthState.WaitingForPhone,
                    connectionState = TelegramConnectionState.Connected,
                    onBack = {},
                    onContinue = submitted::add,
                    onReconnect = {},
                    onProxySettings = {},
                    onQrLogin = {},
                    onCancelQrLogin = {}
                )
            }
        }

        compose.onNode(hasSetTextAction()).performTextClearance().performTextInput("123")
        compose.onNode(hasSetTextAction()).performImeAction()
        compose.runOnIdle { assertEquals(emptyList<String>(), submitted) }
    }

    @Test
    fun codeDoneSubmitsOnlyAValidCode() {
        val submitted = mutableListOf<String>()
        compose.setContent {
            BeyGramTheme {
                LoginCodeScreen(
                    phone = "+7 999 123-45-67",
                    authState = AuthState.WaitingForCode("+7 999 123-45-67"),
                    onBack = {},
                    onComplete = submitted::add,
                    onResendCode = {}
                )
            }
        }

        compose.onNode(hasSetTextAction()).performTextInput("1234")
        compose.onNode(hasSetTextAction()).performImeAction()
        compose.runOnIdle { assertEquals(listOf("1234"), submitted) }
    }

    @Test
    fun passwordDoneSubmitsEnteredPassword() {
        val submitted = mutableListOf<String>()
        compose.setContent {
            BeyGramTheme {
                LoginPasswordScreen(
                    hint = "",
                    authState = AuthState.WaitingForPassword(""),
                    onBack = {},
                    onSubmit = submitted::add
                )
            }
        }

        compose.onNode(hasSetTextAction()).performTextInput("correct horse")
        compose.onNode(hasSetTextAction()).performImeAction()
        compose.runOnIdle { assertEquals(listOf("correct horse"), submitted) }
    }
}
