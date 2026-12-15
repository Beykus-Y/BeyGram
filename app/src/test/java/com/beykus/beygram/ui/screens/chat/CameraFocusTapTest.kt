package com.beykus.beygram.ui.screens.chat

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A real pointer event at an edge must focus where the visible ring is drawn, not at the raw tap. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class CameraFocusTapTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun edgeTapDispatchesTheDrawnRingCentre() {
        var tapped: Offset? = null
        compose.setContent {
            Box(Modifier.fillMaxSize().cameraFocusTap(Unit) { tapped = it })
        }

        compose.onRoot().performTouchInput { click(Offset(1f, 1f)) }

        compose.runOnIdle {
            val halfRingPx = with(compose.density) { CameraFocusRingSize.toPx() / 2f }
            assertEquals(halfRingPx, requireNotNull(tapped).x, 0.5f)
            assertEquals(halfRingPx, requireNotNull(tapped).y, 0.5f)
        }
    }
}
