package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.semantics.SemanticsActions
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.ui.design.LocalGlassBackdrop
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.design.glassBackdropSource
import com.beykus.beygram.ui.design.rememberGlassBackdrop
import com.beykus.beygram.ui.screens.chat.CameraExposure
import com.beykus.beygram.ui.screens.chat.CameraFocusControls
import com.beykus.beygram.ui.screens.chat.CameraFocusIndicator
import com.beykus.beygram.ui.screens.chat.CameraFocusStatus
import com.beykus.beygram.ui.screens.chat.cameraExposureForUi
import com.beykus.beygram.ui.screens.chat.cameraExposureRailHeightPx
import com.beykus.beygram.ui.screens.chat.cameraExposureRailLeftPx
import com.beykus.beygram.ui.screens.chat.cameraExposureVerticalBounds
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.DarkTokens
import com.beykus.beygram.ui.theme.LightTokens
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Synthetic focus/EV viewfinder states across styles, brightness, and live-scene contrast. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class CameraFocusScreenshotTest(
    private val style: DesignStyle,
    private val dark: Boolean,
    private val sceneName: String
) {
    @get:Rule val compose = createComposeRule()

    @Test
    fun focusRailStaysReadableAndAdjustableAcrossScenes() {
        val exposure = mutableIntStateOf(2)
        compose.setContent {
            BeyGramTheme(
                darkTheme = dark,
                tokens = if (dark) DarkTokens else LightTokens,
                design = designFor(style, GlassQuality.Balanced)
            ) {
                val backdrop = rememberGlassBackdrop()
                CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val bottomChromeTopPx = with(LocalDensity.current) { maxHeight.toPx() }
                        Box(
                            Modifier.fillMaxSize()
                                .background(sceneBrush(sceneName))
                                .glassBackdropSource(backdrop)
                        )
                        val point = when (sceneName) {
                            "light" -> Offset(70f, 180f)
                            "dark" -> Offset(630f, 650f)
                            else -> Offset(700f, 1450f)
                        }
                        CameraFocusControls(
                            CameraFocusIndicator(point, 1L, CameraFocusStatus.Focused),
                            CameraExposure(-3..3, exposure.intValue),
                            { exposure.intValue = it },
                            bottomChromeTopPx
                        )
                    }
                }
            }
        }
        compose.onNodeWithContentDescription("Focus locked").assertExists()
        compose.onNodeWithContentDescription("Exposure").assertExists()
        compose.onNodeWithContentDescription("Reset exposure").assertExists()
        val minimumTouchTargetPx = with(compose.density) { 48.dp.toPx() }
        val trackBounds = compose.onNodeWithContentDescription("Exposure").fetchSemanticsNode().boundsInRoot
        val resetTouchBounds = compose.onNodeWithContentDescription("Reset exposure").fetchSemanticsNode().boundsInRoot
        assertTrue("EV track preserves a 48dp touch width", trackBounds.width >= minimumTouchTargetPx - 1f)
        assertTrue("EV track preserves a 48dp touch height", trackBounds.height >= minimumTouchTargetPx - 1f)
        assertTrue("Reset preserves a 48dp touch target", resetTouchBounds.width >= minimumTouchTargetPx - 1f)
        assertTrue("Reset preserves a 48dp touch target", resetTouchBounds.height >= minimumTouchTargetPx - 1f)
        compose.runOnIdle {
            val focusBounds = compose.onNodeWithContentDescription("Focus locked").fetchSemanticsNode().boundsInRoot
            val exposureBounds = compose.onNodeWithTag("cameraExposureRailBounds").fetchSemanticsNode().boundsInRoot
            assertTrue(
                "The EV rail must not cover the focus frame",
                exposureBounds.left >= focusBounds.right || exposureBounds.right <= focusBounds.left ||
                    exposureBounds.top >= focusBounds.bottom || exposureBounds.bottom <= focusBounds.top
            )
        }
        when {
            System.getProperty("roborazzi.test.record") == "true" ->
                compose.onRoot().captureRoboImage(goldenPath())
            System.getProperty("roborazzi.test.compare") == "true" ->
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/${goldenPath().substringAfter("src/test/screenshots/")}")
        }
        val exposureNode = compose.onNodeWithContentDescription("Exposure")
        val endpointInsetPx = with(compose.density) { 12.dp.toPx() }
        val trackHeightPx = exposureNode.fetchSemanticsNode().boundsInRoot.height
        exposureNode.performTouchInput { swipeUp(startY = trackHeightPx - endpointInsetPx, endY = endpointInsetPx) }
        compose.runOnIdle { assertEquals("A drag to the drawn top endpoint reaches max EV", 3, exposure.intValue) }
        exposureNode.performTouchInput { click() }
        compose.runOnIdle { assertEquals("A tap at the track midpoint reaches neutral EV", 0, exposure.intValue) }
        exposureNode.performTouchInput { swipeDown(startY = endpointInsetPx, endY = trackHeightPx - endpointInsetPx) }
        compose.runOnIdle { assertEquals("A drag to the drawn bottom endpoint reaches min EV", -3, exposure.intValue) }
        exposureNode.performSemanticsAction(SemanticsActions.SetProgress) { setProgress ->
            assertEquals(true, setProgress(3f))
        }
        compose.runOnIdle { assertEquals(3, exposure.intValue) }
        exposureNode.performSemanticsAction(SemanticsActions.SetProgress) { request ->
            assertFalse(request(Float.NaN))
        }
        compose.runOnIdle { assertEquals(3, exposure.intValue) }
        compose.onNodeWithContentDescription("Reset exposure").performClick()
        compose.runOnIdle { assertEquals(0, exposure.intValue) }
    }

    @Test
    fun fixedExposureDoesNotRenderAdjustment() {
        compose.setContent {
            BeyGramTheme(
                darkTheme = dark,
                tokens = if (dark) DarkTokens else LightTokens,
                design = designFor(style, GlassQuality.Balanced)
            ) {
                CameraFocusControls(CameraFocusIndicator(Offset(40f, 40f), 1L, CameraFocusStatus.Metered), null, {})
            }
        }
        compose.onNodeWithContentDescription("Exposure metered").assertExists()
        compose.onNodeWithContentDescription("Reset exposure").assertDoesNotExist()
    }

    @Test
    fun singleValueExposureRangeDoesNotRenderAdjustment() {
        compose.setContent {
            BeyGramTheme(
                darkTheme = dark,
                tokens = if (dark) DarkTokens else LightTokens,
                design = designFor(style, GlassQuality.Balanced)
            ) {
                CameraFocusControls(
                    CameraFocusIndicator(Offset(40f, 40f), 1L, CameraFocusStatus.Metered),
                    CameraExposure(2..2, 2),
                    {}
                )
            }
        }
        compose.onNodeWithContentDescription("Exposure").assertDoesNotExist()
        compose.onNodeWithContentDescription("Reset exposure").assertDoesNotExist()
    }

    @Test
    fun railStaysHiddenUntilBottomChromeIsMeasured() {
        compose.setContent {
            BeyGramTheme(
                darkTheme = dark,
                tokens = if (dark) DarkTokens else LightTokens,
                design = designFor(style, GlassQuality.Balanced)
            ) {
                CameraFocusControls(
                    CameraFocusIndicator(Offset(40f, 40f), 1L, CameraFocusStatus.Focused),
                    CameraExposure(-3..3, 0),
                    {}
                )
            }
        }
        compose.onNodeWithContentDescription("Exposure").assertDoesNotExist()
        compose.onNodeWithContentDescription("Reset exposure").assertDoesNotExist()
    }

    @Test
    fun railIsHiddenWhenViewportIsNarrowerThanItsTouchTarget() {
        compose.setContent {
            BeyGramTheme(
                darkTheme = dark,
                tokens = if (dark) DarkTokens else LightTokens,
                design = designFor(style, GlassQuality.Balanced)
            ) {
                val bottom = with(LocalDensity.current) { 220.dp.toPx() }
                Box(Modifier.size(40.dp, 220.dp)) {
                    CameraFocusControls(
                        CameraFocusIndicator(Offset(40f, 80f), 1L, CameraFocusStatus.Focused),
                        CameraExposure(-3..3, 0),
                        {},
                        bottom
                    )
                }
            }
        }
        compose.onNodeWithContentDescription("Exposure").assertDoesNotExist()
        compose.onNodeWithContentDescription("Reset exposure").assertDoesNotExist()
    }

    @Test
    fun settingsAndRecordingStatesHideExposureAndIgnoreTouches() {
        val currentExposure = mutableIntStateOf(0)
        val settingsExpanded = mutableStateOf(false)
        val recordingOrStarting = mutableStateOf(false)
        compose.setContent {
            BeyGramTheme(
                darkTheme = dark,
                tokens = if (dark) DarkTokens else LightTokens,
                design = designFor(style, GlassQuality.Balanced)
            ) {
                val density = LocalDensity.current
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val bottom = with(density) { maxHeight.toPx() }
                    CameraFocusControls(
                        CameraFocusIndicator(Offset(80f, 80f), 1L, CameraFocusStatus.Focused),
                        cameraExposureForUi(
                            CameraExposure(-3..3, currentExposure.intValue),
                            settingsExpanded.value,
                            recordingOrStarting.value
                        ),
                        { currentExposure.intValue = it },
                        bottom
                    )
                }
            }
        }
        compose.onNodeWithContentDescription("Exposure").assertExists()
        compose.runOnIdle { settingsExpanded.value = true }
        compose.onNodeWithContentDescription("Exposure").assertDoesNotExist()
        compose.onNodeWithContentDescription("Reset exposure").assertDoesNotExist()
        compose.onRoot().performTouchInput { click(Offset(80f, 80f)) }
        compose.runOnIdle {
            assertEquals(0, currentExposure.intValue)
            settingsExpanded.value = false
            recordingOrStarting.value = true
        }
        compose.onNodeWithContentDescription("Exposure").assertDoesNotExist()
        compose.onNodeWithContentDescription("Reset exposure").assertDoesNotExist()
        compose.onRoot().performTouchInput { click(Offset(80f, 80f)) }
        compose.runOnIdle { assertEquals(0, currentExposure.intValue) }
    }

    @Test
    fun railIsHiddenWhenMeasuredBottomChromeLeavesInsufficientSpace() {
        compose.setContent {
            BeyGramTheme(
                darkTheme = dark,
                tokens = if (dark) DarkTokens else LightTokens,
                design = designFor(style, GlassQuality.Balanced)
            ) {
                val density = LocalDensity.current
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val tooHighChrome = with(density) { 110.dp.toPx() }
                    Box(Modifier.size(240.dp, 220.dp)) {
                        CameraFocusControls(
                            CameraFocusIndicator(Offset(80f, 80f), 1L, CameraFocusStatus.Focused),
                            CameraExposure(-3..3, 0),
                            {},
                            tooHighChrome
                        )
                    }
                }
            }
        }
        compose.onNodeWithContentDescription("Exposure").assertDoesNotExist()
        compose.onNodeWithContentDescription("Reset exposure").assertDoesNotExist()
    }

    @Test
    fun railFitsBetweenSafeInsetsAndMeasuredBottomChromeWhenRoomExists() {
        val bottomChromeTopPx = with(compose.density) { 190.dp.toPx() }
        compose.setContent {
            BeyGramTheme(
                darkTheme = dark,
                tokens = if (dark) DarkTokens else LightTokens,
                design = designFor(style, GlassQuality.Balanced)
            ) {
                Box(Modifier.size(240.dp, 220.dp)) {
                    CameraFocusControls(
                        CameraFocusIndicator(Offset(80f, 80f), 1L, CameraFocusStatus.Focused),
                        CameraExposure(-3..3, 0),
                        {},
                        bottomChromeTopPx
                    )
                }
            }
        }
        val resetBounds = compose.onNodeWithContentDescription("Reset exposure").fetchSemanticsNode().boundsInRoot
        val bottomGapPx = with(compose.density) { 8.dp.toPx() }
        assertTrue(resetBounds.bottom <= bottomChromeTopPx - bottomGapPx + 1f)
    }

    @Test
    fun verticalBoundsRespectSystemInsetsAndMeasuredChrome() {
        val bounds = cameraExposureVerticalBounds(
            heightPx = 300f,
            safeTopPx = 24f,
            safeBottomPx = 30f,
            bottomChromeTopPx = 260f,
            railHeightPx = 148f,
            edgeGapPx = 8f
        )
        assertEquals(32f, bounds?.minTopPx)
        assertEquals(104f, bounds?.maxTopPx)
        val compactHeight = cameraExposureRailHeightPx(
            heightPx = 220f,
            safeTopPx = 24f,
            safeBottomPx = 30f,
            bottomChromeTopPx = 180f,
            preferredHeightPx = 148f,
            minimumHeightPx = 104f,
            edgeGapPx = 8f
        )
        assertEquals(140f, compactHeight)
        val compactBounds = cameraExposureVerticalBounds(
            heightPx = 220f,
            safeTopPx = 24f,
            safeBottomPx = 30f,
            bottomChromeTopPx = 180f,
            railHeightPx = requireNotNull(compactHeight),
            edgeGapPx = 8f
        )
        assertEquals(32f, compactBounds?.minTopPx)
        assertEquals(32f, compactBounds?.maxTopPx)
        assertNull(
            cameraExposureRailHeightPx(
                heightPx = 220f,
                safeTopPx = 24f,
                safeBottomPx = 30f,
                bottomChromeTopPx = 140f,
                preferredHeightPx = 148f,
                minimumHeightPx = 104f,
                edgeGapPx = 8f
            )
        )
        val left = cameraExposureRailLeftPx(
            focusXpx = 700f,
            viewportWidthPx = 720f,
            ringWidthPx = 104f,
            railWidthPx = 96f,
            gapPx = 72f,
            safeLeftPx = 0f,
            safeRightPx = 0f
        )
        assertEquals(448f, left)
        assertNull(
            cameraExposureRailLeftPx(
                focusXpx = 100f,
                viewportWidthPx = 200f,
                ringWidthPx = 52f,
                railWidthPx = 48f,
                gapPx = 36f,
                safeLeftPx = 24f,
                safeRightPx = 32f
            )
        )
    }

    private fun goldenPath() = "src/test/screenshots/camera_focus_exposure_${style.name}_${if (dark) "dark" else "light"}_$sceneName.png"

    private fun sceneBrush(scene: String) = when (scene) {
        "light" -> Brush.verticalGradient(listOf(Color.White, Color(0xFFF2E8D8)))
        "dark" -> Brush.verticalGradient(listOf(Color(0xFF07080A), Color(0xFF222833)))
        else -> Brush.linearGradient(listOf(Color(0xFFEF4F89), Color(0xFF182A67), Color(0xFFE6C746), Color(0xFF10291F)))
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}_{1}_{2}")
        fun cases(): List<Array<Any>> = DesignStyle.entries.flatMap { style ->
            listOf(false, true).flatMap { dark ->
                listOf("light", "dark", "busy").map { scene -> arrayOf<Any>(style, dark, scene) }
            }
        }
    }
}

/** Keeps the focus/EV surface available and legible in a short synthetic camera viewport. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h360dp-xhdpi", application = Application::class)
class CameraFocusCompactViewportScreenshotTest(
    private val style: DesignStyle,
    private val dark: Boolean,
    private val sceneName: String
) {
    @get:Rule val compose = createComposeRule()

    @Test
    fun exposureRailCompactsWithoutTouchOrChromeOverlap() {
        compose.setContent {
            BeyGramTheme(
                darkTheme = dark,
                tokens = if (dark) DarkTokens else LightTokens,
                design = designFor(style, GlassQuality.Balanced)
            ) {
                val backdrop = rememberGlassBackdrop()
                CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                    BoxWithConstraints(Modifier.size(360.dp, 360.dp)) {
                        val density = LocalDensity.current
                        val bottomChromeTopPx = with(density) { 150.dp.toPx() }
                        Box(Modifier.fillMaxSize().background(sceneBrush(sceneName)).glassBackdropSource(backdrop))
                        CameraFocusControls(
                            CameraFocusIndicator(
                                Offset(with(density) { 180.dp.toPx() }, with(density) { 152.dp.toPx() }),
                                1L,
                                CameraFocusStatus.Focused
                            ),
                            CameraExposure(-3..3, 1),
                            {},
                            bottomChromeTopPx
                        )
                    }
                }
            }
        }

        compose.onNodeWithContentDescription("Exposure").assertExists()
        compose.onNodeWithContentDescription("Reset exposure").assertExists()
        val density = compose.density
        val railBounds = compose.onNodeWithTag("cameraExposureRailBounds").fetchSemanticsNode().boundsInRoot
        val trackBounds = compose.onNodeWithContentDescription("Exposure").fetchSemanticsNode().boundsInRoot
        val resetBounds = compose.onNodeWithContentDescription("Reset exposure").fetchSemanticsNode().boundsInRoot
        val focusBounds = compose.onNodeWithContentDescription("Focus locked").fetchSemanticsNode().boundsInRoot
        val preferredHeightPx = with(density) { 148.dp.toPx() }
        val minimumHeightPx = with(density) { 104.dp.toPx() }
        val bottomChromeTopPx = with(density) { 150.dp.toPx() }
        val edgeGapPx = with(density) { 8.dp.toPx() }
        assertTrue("short viewport uses a compact but usable EV rail", railBounds.height in minimumHeightPx..preferredHeightPx)
        assertTrue("EV reset stays above the lower controls", resetBounds.bottom <= bottomChromeTopPx - edgeGapPx + 1f)
        val minimumTouchTargetPx = with(density) { 48.dp.toPx() }
        assertTrue("compact EV track retains a 48dp touch target", trackBounds.width >= minimumTouchTargetPx - 1f)
        assertTrue("compact EV track retains a 48dp touch target", trackBounds.height >= minimumTouchTargetPx - 1f)
        assertTrue("EV reset retains its 48dp touch target", resetBounds.width >= minimumTouchTargetPx - 1f)
        assertTrue("EV reset retains its 48dp touch target", resetBounds.height >= minimumTouchTargetPx - 1f)
        assertTrue(
            "EV rail does not cover the focus indicator",
            railBounds.right <= focusBounds.left || railBounds.left >= focusBounds.right ||
                railBounds.bottom <= focusBounds.top || railBounds.top >= focusBounds.bottom
        )

        when {
            System.getProperty("roborazzi.test.record") == "true" ->
                compose.onRoot().captureRoboImage(goldenPath())
            System.getProperty("roborazzi.test.compare") == "true" ->
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/${goldenPath().substringAfter("src/test/screenshots/")}")
        }
    }

    private fun goldenPath() = "src/test/screenshots/camera_focus_compact_${style.name}_${if (dark) "dark" else "light"}_$sceneName.png"

    private fun sceneBrush(scene: String) = when (scene) {
        "light" -> Brush.verticalGradient(listOf(Color.White, Color(0xFFF2E8D8)))
        else -> Brush.verticalGradient(listOf(Color(0xFF07080A), Color(0xFF222833)))
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}_{1}_{2}")
        fun cases(): List<Array<Any>> = DesignStyle.entries.flatMap { style ->
            listOf(false, true).flatMap { dark ->
                listOf("light", "dark").map { scene -> arrayOf<Any>(style, dark, scene) }
            }
        }
    }
}
