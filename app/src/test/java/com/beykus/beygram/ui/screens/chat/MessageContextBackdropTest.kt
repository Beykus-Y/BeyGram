package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MessageContextBackdropTest {
    @get:Rule val compose = createComposeRule()

    @Test fun composerIsBlockedByTheModalBackdropAndTapOutsideStillDismisses() {
        val composerClicks = AtomicInteger()
        val dismisses = AtomicInteger()
        compose.setContent {
            Box(Modifier.size(200.dp, 400.dp).testTag("host")) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(100.dp)
                        .clickable { composerClicks.incrementAndGet() }.testTag("composer-action")
                )
                MessageContextBackdrop(
                    rootBounds = Rect(0f, 0f, 200f, 400f),
                    composerBounds = Rect(0f, 300f, 200f, 400f),
                    progress = 1f,
                    showForeground = true,
                    modifier = Modifier.testTag("modal-backdrop"),
                    onDismiss = { dismisses.incrementAndGet() }
                )
            }
        }

        val host = compose.onNodeWithTag("host")
        val hostBounds = host.fetchSemanticsNode().boundsInRoot
        host.performTouchInput { click(Offset(hostBounds.width / 2f, hostBounds.height * 0.875f)) }
        compose.runOnIdle {
            assertEquals(0, composerClicks.get())
            assertEquals(1, dismisses.get())
        }

        host.performTouchInput { click(Offset(hostBounds.width / 2f, hostBounds.height * 0.2f)) }
        compose.runOnIdle {
            assertEquals(0, composerClicks.get())
            assertEquals(2, dismisses.get())
        }
    }
}
