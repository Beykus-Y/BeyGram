package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.LightTokens
import com.beykus.beygram.ui.accessibility.LocalSystemReducedMotion
import com.beykus.beygram.ui.screens.chat.DictationPhase
import com.beykus.beygram.ui.screens.chat.DictationReviewCard
import com.beykus.beygram.ui.screens.chat.DictationUiState
import com.github.takahirom.roborazzi.captureRoboImage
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
class DictationReviewCardScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun directlyEditableTextAndVoiceAreDistinctAndRendered() {
        val state = mutableStateOf(DictationUiState(
            phase = DictationPhase.Reviewing,
            reviewedText = "Could you send the updated draft before lunch?",
            hasVoice = true,
        ))
        val choice = mutableListOf<String>()
        compose.setContent {
            BeyGramTheme(darkTheme = false, tokens = LightTokens, design = designFor(DesignStyle.Default, GlassQuality.Balanced)) {
                Box(Modifier.width(360.dp).height(350.dp)) {
                DictationReviewCard(
                    ui = state.value, canSendTextDirect = true, focusEditor = false, allowCopy = true,
                    onEdit = { state.value = state.value.copy(reviewedText = it) },
                    onAccept = { choice += if (it) "text:${state.value.reviewedText}" else "draft" },
                    onSendVoice = { choice += "voice" }, onCopy = {}, onCancel = {},
                    )
                }
            }
        }
        compose.onNodeWithTag("dictation_review_text").performTextReplacement("Please send the updated draft before lunch.")
        compose.onNodeWithText("Send text").performClick()
        compose.onNodeWithText("Send voice message").performClick()
        assertEquals(listOf("text:Please send the updated draft before lunch.", "voice"), choice)

        if (System.getProperty("roborazzi.test.record") == "true" || System.getProperty("roborazzi.test.compare") == "true") {
            val path = "build/outputs/roborazzi/review/composer-dictation-editable-text.png"
            java.io.File(path).parentFile?.mkdirs()
            compose.onNodeWithTag("dictation_review").captureRoboImage(path)
        }
    }

    @Test
    fun existingDraftRequiresInsertAndActionsStayReachableAtLargeFontInShortPane() {
        val choice = mutableListOf<String>()
        compose.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f),
                LocalSystemReducedMotion provides true,
            ) {
                Box(Modifier.width(250.dp).height(155.dp)) {
                    DictationReviewCard(
                        ui = DictationUiState(phase = DictationPhase.Reviewing, reviewedText = "Edited words", hasVoice = true),
                        canSendTextDirect = false, focusEditor = false, allowCopy = false, onEdit = {},
                        onAccept = { choice += if (it) "unexpected-send" else "draft" },
                        onSendVoice = { choice += "voice" }, onCopy = {}, onCancel = {},
                    )
                }
            }
        }
        compose.onNodeWithText("Send text").assertDoesNotExist()
        compose.onNodeWithTag("dictation_review_accept_text").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithTag("dictation_review_send_voice").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(listOf("draft", "voice"), choice)
    }
}
