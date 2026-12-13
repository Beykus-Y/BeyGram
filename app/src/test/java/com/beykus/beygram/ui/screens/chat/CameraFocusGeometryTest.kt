package com.beykus.beygram.ui.screens.chat

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Test

/** The focus mark and the CameraX metering point must resolve to one shared centre. */
class CameraFocusGeometryTest {
    private val ringSizePx = 104f
    private val viewportWidthPx = 720f
    private val viewportHeightPx = 1280f

    @Test
    fun interiorTapKeepsItsCentre() {
        assertEquals(
            Offset(300f, 420f),
            cameraFocusRingCenter(Offset(300f, 420f), viewportWidthPx, viewportHeightPx, ringSizePx)
        )
    }

    @Test
    fun edgeTapsUseTheSameInsetCentreForDrawingAndMetering() {
        assertEquals(
            Offset(52f, 52f),
            cameraFocusRingCenter(Offset(2f, 3f), viewportWidthPx, viewportHeightPx, ringSizePx)
        )
        assertEquals(
            Offset(668f, 1228f),
            cameraFocusRingCenter(Offset(718f, 1278f), viewportWidthPx, viewportHeightPx, ringSizePx)
        )
    }

    @Test
    fun narrowViewportClampsWithoutLeavingTheVisibleArea() {
        val centre = cameraFocusRingCenter(Offset(0f, 0f), 80f, 60f, ringSizePx)
        assertEquals(52f, centre.x)
        assertEquals(52f, centre.y)
    }
}
