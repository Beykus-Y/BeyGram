package com.beykus.beygram.ui.screens.profile

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.AppearanceConfig
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.ThemeMode
import com.beykus.beygram.domain.model.ProfileKind
import com.beykus.beygram.ui.design.rememberDesign
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.tokensFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp")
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
    fun threeRealActionsShareOnePhoneRowAndSoundSpeaksItsCurrentAction() {
        val style = mutableStateOf(DesignStyle.Material2)
        val muted = mutableStateOf(false)
        val app = RuntimeEnvironment.getApplication()
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 1f, fontScale = 1f)) {
                BeyGramTheme(design = rememberDesign(AppearanceConfig(designStyle = style.value))) {
                    // A 360dp profile gives its hero row 328dp between the real 16dp side insets.
                    Box(Modifier.width(328.dp)) {
                        ChatProfileHeroActions(ProfileKind.Person, {}, muted.value, { muted.value = !muted.value }, {})
                    }
                }
            }
        }
        val chat = compose.onNodeWithTag("chat_profile_return")
        val sound = compose.onNodeWithTag("chat_profile_sound")
        val gift = compose.onNodeWithTag("chat_profile_gift")
        for (skin in DesignStyle.entries) {
            compose.runOnIdle { style.value = skin }
            val boxes = listOf(chat, sound, gift).map { node ->
                node.assertIsDisplayed().assertHasClickAction().fetchSemanticsNode().boundsInRoot
            }
            assertTrue(boxes.all { it.width >= 48f && it.height >= 48f })
            assertTrue(boxes.zipWithNext().all { (left, right) -> left.right <= right.left })
            assertEquals(boxes.first().center.y, boxes.last().center.y, 1f)
        }

        compose.onNodeWithText(app.getString(R.string.chat_settings_sound)).assertIsDisplayed()
        assertEquals(app.getString(R.string.profile_action_return_chat),
            chat.fetchSemanticsNode().config[SemanticsActions.OnClick].label)
        val before = sound.fetchSemanticsNode().config
        assertEquals(ToggleableState.On, before[SemanticsProperties.ToggleableState])
        assertEquals(app.getString(R.string.feature_mute_chat), before[SemanticsActions.OnClick].label)
        sound.performClick()
        val after = sound.fetchSemanticsNode().config
        assertEquals(ToggleableState.Off, after[SemanticsProperties.ToggleableState])
        assertEquals(app.getString(R.string.a11y_chat_muted), after[SemanticsProperties.StateDescription])
        assertEquals(app.getString(R.string.feature_unmute_chat), after[SemanticsActions.OnClick].label)
    }

    @Test
    fun amoLedGlassActionsRemainUsableAtDoubleText() {
        val config = AppearanceConfig(mode = ThemeMode.Amoled, designStyle = DesignStyle.LiquidGlass)
        val tokens = tokensFor(config, systemDark = false)
        val muted = mutableStateOf(false)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 1f, fontScale = 2f)) {
                BeyGramTheme(darkTheme = true, tokens = tokens, design = rememberDesign(config)) {
                    // A 320dp detail pane uses 12dp side insets at this font scale.
                    Box(Modifier.width(296.dp)) {
                        ChatProfileHeroActions(ProfileKind.Person, {}, muted.value, { muted.value = !muted.value }, {})
                    }
                }
            }
        }
        for (tag in listOf("chat_profile_return", "chat_profile_sound", "chat_profile_gift")) {
            val bounds = compose.onNodeWithTag(tag).assertIsDisplayed().assertHasClickAction().fetchSemanticsNode().boundsInRoot
            assertTrue(bounds.width >= 48f && bounds.height >= 48f)
        }
        compose.onNodeWithTag("chat_profile_sound").performClick()
        compose.runOnIdle { assertTrue(muted.value) }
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
        val amoled = tokensFor(AppearanceConfig(mode = ThemeMode.Amoled), systemDark = false)
        val dark = tokensFor(AppearanceConfig(mode = ThemeMode.Dark), systemDark = true)
        val light = tokensFor(AppearanceConfig(mode = ThemeMode.Light), systemDark = false)
        assertTrue(profileAmoledGlassControls(DesignStyle.LiquidGlass, dark = true, background = amoled.bg))
        assertFalse(profileAmoledGlassControls(DesignStyle.LiquidGlass, dark = true, background = dark.bg))
        assertFalse(profileAmoledGlassControls(DesignStyle.LiquidGlass, dark = false, background = light.bg))
        for (style in DesignStyle.entries.filter { it != DesignStyle.LiquidGlass }) {
            assertFalse(profileAmoledGlassControls(style, dark = true, background = amoled.bg))
        }
    }
}
