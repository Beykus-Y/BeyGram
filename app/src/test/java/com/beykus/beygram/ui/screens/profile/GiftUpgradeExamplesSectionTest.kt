package com.beykus.beygram.ui.screens.profile

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.GiftUpgradeExamples
import com.beykus.beygram.ui.theme.BeyGramTheme
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class GiftUpgradeExamplesSectionTest {
    @get:Rule val compose = createComposeRule()

    private val ready = GiftUpgradeExamples(
        models = listOf("Model one"), symbols = listOf("Symbol one"),
        backdrops = listOf("Night sky", "Without palette"),
        backdropColors = mapOf("Night sky" to GiftUpgradeExamples.BackdropColors(0x0044EE, 0x112233)),
    )

    @Test
    fun backdropColorIsReadOnlyAndMissingColorsKeepAnAccessibleName() {
        val calls = AtomicInteger()
        val request = RuntimeEnvironment.getApplication().getString(R.string.gifts_upgrade_samples)
        val swatches = compose.onAllNodesWithTag("gift_upgrade_backdrop_swatch", useUnmergedTree = true)
        compose.setContent {
            BeyGramTheme {
                GiftUpgradeExamplesSection(42L, "received-fixture") {
                    assertEquals(42L, it)
                    calls.incrementAndGet()
                    Result.success(ready)
                }
            }
        }
        swatches.assertCountEquals(0)
        compose.onNodeWithText(request).performClick()
        compose.onNodeWithText("Model one").assertIsDisplayed()
        compose.onNodeWithText("Symbol one").assertIsDisplayed()
        compose.onNodeWithText("Night sky").assertIsDisplayed()
        compose.onNodeWithText("Without palette").assertIsDisplayed()
        swatches.assertCountEquals(1)
        val node = swatches.fetchSemanticsNodes().single()
        assertNull(node.config.getOrNull(SemanticsActions.OnClick))
        assertNull(node.config.getOrNull(SemanticsProperties.ContentDescription))
        assertEquals(1, calls.get())
    }

    @Test
    fun switchingReceivedGiftDiscardsThePriorReadEvenWhenTheRegularIdIsTheSame() {
        val received = mutableStateOf("received-one")
        val started = AtomicInteger()
        val late = CompletableDeferred<GiftUpgradeExamples>()
        val request = RuntimeEnvironment.getApplication().getString(R.string.gifts_upgrade_samples)
        compose.setContent {
            val target = received.value
            BeyGramTheme {
                GiftUpgradeExamplesSection(42L, target) {
                    started.incrementAndGet()
                    Result.success(if (target == "received-one") late.await() else ready)
                }
            }
        }
        compose.onNodeWithText(request).performClick()
        compose.waitUntil(5_000) { started.get() == 1 }
        compose.runOnIdle { received.value = "received-two" }
        late.complete(GiftUpgradeExamples(emptyList(), emptyList(), listOf("Stale backdrop")))
        compose.onNodeWithText("Stale backdrop").assertDoesNotExist()
        compose.onNodeWithText("Night sky").assertDoesNotExist()
        compose.onNodeWithText(request).performClick()
        compose.onNodeWithText("Night sky").assertIsDisplayed()
        compose.onNodeWithText("Stale backdrop").assertDoesNotExist()
        assertEquals(2, started.get())
    }
}
