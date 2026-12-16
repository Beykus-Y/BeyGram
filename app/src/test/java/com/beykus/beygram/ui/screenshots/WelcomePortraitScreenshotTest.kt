package com.beykus.beygram.ui.screenshots

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.beykus.beygram.data.tdlib.TdLibReadiness
import com.beykus.beygram.data.tdlib.TdLibRuntimeStatus
import com.beykus.beygram.domain.model.AuthState
import com.beykus.beygram.ui.screens.start.StartScreen
import com.beykus.beygram.ui.theme.*
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Review captures of production composables with synthetic readiness, no TDLib user or device. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-rRU-w360dp-h780dp-xhdpi", application = Application::class)
class WelcomePortraitScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test fun portraits() = welcome("portrait")

    @Config(qualifiers = "de-rDE-w320dp-h568dp-xhdpi")
    @Test fun compact() = welcome("compact")

    private fun welcome(size: String) {
        var logins = 0
        var proxies = 0
        val tokens = mutableStateOf(LightTokens)
        val ready = TdLibReadiness(true, TdLibRuntimeStatus.Available, TdLibRuntimeStatus.Available)
        compose.setContent {
            BeyGramTheme(darkTheme = tokens.value != LightTokens, tokens = tokens.value) {
                Box(Modifier.fillMaxSize().testTag("viewport")) {
                    StartScreen(ready, AuthState.WaitingForPhone, { proxies++ }, { logins++ })
                }
            }
        }
        compose.onNodeWithTag("start-first-light").assertIsSelected()
        capture("$size-dawn")
        compose.onNodeWithTag("start-silk-tide").performClick().assertIsSelected()
        capture("$size-silk")
        compose.runOnIdle { tokens.value = DarkTokens }
        capture("$size-silk-night")
        compose.onNodeWithTag("start-first-light").performClick()
        capture("$size-dawn-night")
        compose.runOnIdle { tokens.value = DarkTokens.toAmoled() }
        capture("$size-dawn-black")
        compose.onNodeWithTag("start-login").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithTag("start-proxy").performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, logins)
            assertEquals(1, proxies)
        }
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val frame = compose.onNodeWithTag("viewport").captureToImage().asAndroidBitmap()
        check(frame.width > 0 && frame.height > frame.width)
        val file = File("build/outputs/roborazzi/review/welcome-$name.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { check(frame.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
