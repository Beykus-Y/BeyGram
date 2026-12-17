package com.beykus.beygram.ui.screens.profile

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class ChatProfileQuickActionsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun secondaryActionWrapsAtDoubleTextAndUsesItsOwnCallback() {
        val clicks = mutableListOf<String>()
        val returnLabel = "Перейти в чат"
        val soundLabel = "Включить уведомления"
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 1f, fontScale = 2f)) {
                BeyGramTheme {
                    Box(Modifier.width(320.dp)) {
                        ChatProfileQuickActions(
                            listOf(
                                ChatProfileQuickAction(returnLabel, Icons.Rounded.Chat, { clicks += "return" }),
                                ChatProfileQuickAction(soundLabel, Icons.Rounded.Chat, { clicks += "sound" }, "sound"),
                            ),
                        )
                    }
                }
            }
        }
        compose.onNodeWithText(returnLabel).assertIsDisplayed()
        compose.onNodeWithText(soundLabel).assertIsDisplayed()
        compose.onNodeWithTag("chat_profile_return").assertHasClickAction().performClick()
        compose.onNodeWithTag("sound").assertHasClickAction().performClick()
        compose.runOnIdle { assertEquals(listOf("return", "sound"), clicks) }
    }

    @Test
    fun onlyGlassUsesGlassAndStylesKeepTheirOwnGeometry() {
        val all = DesignStyle.entries.associateWith { profileInlineChrome(it, dark = false) }
        assertEquals(listOf(DesignStyle.LiquidGlass), all.filterValues { it.glass }.keys.toList())
        assertEquals(8.dp, all.getValue(DesignStyle.Material2).actionRadius)
        assertTrue(all.getValue(DesignStyle.Material2).dayElevation > 0.dp)
        assertTrue(profileInlineChrome(DesignStyle.Material2, dark = true).divider)
        assertEquals(0.dp, profileInlineChrome(DesignStyle.Material2, dark = true).dayElevation)
        assertEquals(24.dp, all.getValue(DesignStyle.Material3).actionRadius)
        assertFalse(all.getValue(DesignStyle.Material3).divider)
        assertTrue(all.getValue(DesignStyle.Signature) != all.getValue(DesignStyle.Default))
        assertTrue(profileInlineWrap(320.dp, 2f))
        assertFalse(profileInlineWrap(360.dp, 1f))
    }
}
