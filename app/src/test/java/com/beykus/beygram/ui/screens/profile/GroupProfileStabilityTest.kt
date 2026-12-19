package com.beykus.beygram.ui.screens.profile

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.beykus.beygram.R
import com.beykus.beygram.data.appearance.AppearanceConfig
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.ThemeMode
import com.beykus.beygram.data.presence.LastSeenStyle
import com.beykus.beygram.domain.model.AvatarPhoto
import com.beykus.beygram.domain.model.MediaFileState
import com.beykus.beygram.domain.model.ProfileInfo
import com.beykus.beygram.domain.model.ProfileKind
import com.beykus.beygram.domain.model.ProfileState
import com.beykus.beygram.ui.design.rememberDesign
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.tokensFor
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GroupProfileStabilityTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun narrowLargeTextGroupKeepsOneHeadingAndRetiresTheScrolledPhotoAction() {
        val app = RuntimeEnvironment.getApplication()
        val name = "A group with a long title"
        val photo = AvatarPhoto(71, 72)
        val info = mutableStateOf(
            ProfileInfo(
                id = 7L, title = name, kind = ProfileKind.Group,
                bio = "A line of synthetic profile details. ".repeat(30),
                canListMembers = true, memberCount = 127,
            ),
        )
        var opened = 0
        val appearance = AppearanceConfig(mode = ThemeMode.Amoled, designStyle = DesignStyle.LiquidGlass)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 1f, fontScale = 2f)) {
                BeyGramTheme(darkTheme = true, tokens = tokensFor(appearance, systemDark = false), design = rememberDesign(appearance)) {
                    Box(Modifier.width(320.dp).height(350.dp)) {
                        GroupProfileScreen(
                            info = info.value, state = ProfileState(info.value), lastSeenStyle = LastSeenStyle.Relative,
                            observeFile = { MutableStateFlow(MediaFileState(id = it)) }, downloadFile = {},
                            onBack = {}, onRefresh = {}, onAvatarClick = { opened++ },
                            onDelete = { Result.success(Unit) }, onDeleted = {}, onMembers = {}, onStatistics = null,
                            sharedMessages = null, confirmExport = { false }, messageRights = { null },
                            forwardMessage = { _, _ -> Result.failure(IllegalStateException("test fixture")) },
                            chats = emptyList(), onContentOpened = {}, onOpenMessage = { _, _ -> },
                            showChatReturnAction = true, protectedContent = false, chatHorizonEnabled = true,
                            chatMuted = false, onToggleChatMute = {},
                        )
                    }
                }
            }
        }

        val photoAction = compose.onNode(hasContentDescription(app.getString(R.string.a11y_profile_photo_open)))
        photoAction.assertDoesNotExist()
        val heading = compose.onNode(
            hasTestTag("horizon_fixed_profile_heading") and hasContentDescription(name) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        )
        val initialHeading = heading.assertIsDisplayed().fetchSemanticsNode()
        val scroll = compose.onNode(hasScrollAction())
        assertTrue(scroll.fetchSemanticsNode().boundsInRoot.top >= initialHeading.boundsInRoot.bottom)
        assertEquals(1, compose.onAllNodes(hasText(name) or hasContentDescription(name)).fetchSemanticsNodes().size)

        compose.runOnIdle { info.value = info.value.copy(photo = photo) }
        photoAction.assertIsDisplayed().assertHasClickAction().performClick()
        compose.runOnIdle { assertEquals(1, opened) }

        fun offset(): Float = scroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        val before = offset()
        scroll.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 80f) }
        compose.waitUntil(5_000) { offset() > before }
        photoAction.assertDoesNotExist()
        val afterScroll = heading.assertIsDisplayed().fetchSemanticsNode()
        assertEquals(initialHeading.id, afterScroll.id)
        assertEquals(initialHeading.boundsInRoot, afterScroll.boundsInRoot)
        assertEquals(1, compose.onAllNodes(hasText(name) or hasContentDescription(name)).fetchSemanticsNodes().size)

        scroll.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -1000f) }
        compose.waitUntil(5_000) { offset() <= before }
        photoAction.assertIsDisplayed().assertHasClickAction().performClick()
        compose.runOnIdle { assertEquals(2, opened) }
    }
}
