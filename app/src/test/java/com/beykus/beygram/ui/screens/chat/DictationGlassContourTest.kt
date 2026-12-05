package com.beykus.beygram.ui.screens.chat

import android.app.Application
import com.beykus.beygram.data.speech.SpeechPcm
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DictationGlassContourTest {
    @Test fun contourLevelsComeFromTheExistingPcmAmplitudeAndMotionOffIsStatic() {
        val quietPcm = SpeechPcm(floatArrayOf(0.01f, -0.02f, 0.004f))
        val loudPcm = SpeechPcm(floatArrayOf(0.07f, -0.20f, 0.03f))
        val quiet = pcmLevel(quietPcm)
        val loud = pcmLevel(loudPcm)

        assertEquals(0.07f, quiet, 0.0001f)
        assertEquals(0.70f, loud, 0.0001f)
        assertTrue(loud > quiet)
        assertEquals(0.70f, dictationContourEnergy(loud, motionOff = false), 0f)
        assertEquals(0f, dictationContourEnergy(loud, motionOff = true), 0f)
        assertEquals(1f, dictationContourEnergy(1.4f, motionOff = false), 0f)
    }

    @Test fun runtimeShaderCompilesAndAcceptsTheCachedContourUniformsOnApi33Plus() {
        val shader = assertNotNullAndReturn(createDictationContourShader())
        shader.setFloatUniform("uResolution", 640f, 320f)
        shader.setFloatUniform("uRadius", 24f)
        shader.setFloatUniform("uEnergy", 0.7f)
        shader.setFloatUniform("uAccent", 0.3f, 0.2f, 0.9f, 1f)
        shader.setFloatUniform("uHighlight", 0.7f, 0.8f, 1f, 1f)
    }

    @Test fun runtimeShaderSelectionKeepsTheCanvasFallbackBelowAndroid13() {
        assertEquals(false, dictationContourSupportsRuntimeShader(32))
        assertEquals(true, dictationContourSupportsRuntimeShader(33))
        assertEquals(true, dictationContourSupportsRuntimeShader(34))
    }

    @Test fun drawFailureQuarantinesShaderButKeepsCanvasFallbackOnEveryReentry() {
        var fallbackDraws = 0
        var shaderTouches = 0
        var diagnostics = 0
        var diagnosticMessage = ""
        val gate = DictationContourShaderGate { error ->
            diagnostics++
            diagnosticMessage = error.message.orEmpty()
        }

        repeat(5) {
            drawDictationContourFrame(
                gate = gate,
                drawCanvasRim = { fallbackDraws++ },
                drawShader = {
                    shaderTouches++
                    throw IllegalStateException("simulated renderer draw failure")
                },
            )
        }

        assertEquals(5, fallbackDraws)
        assertEquals("only the first failed draw may touch the bad shader", 1, shaderTouches)
        assertEquals("draw failure is diagnosed once per composable lifetime", 1, diagnostics)
        assertEquals("simulated renderer draw failure", diagnosticMessage)
        assertFalse(gate.isEnabled)
    }

    @Test fun motionOffDoesNotCreateShaderOrTrackIncomingPcmLevel() {
        assertTrue(dictationContourShouldCreateShader(apiLevel = 33, motionOff = false))
        assertFalse(dictationContourShouldCreateShader(apiLevel = 33, motionOff = true))
        assertFalse(dictationContourShouldCreateShader(apiLevel = 32, motionOff = false))
        assertEquals(0f, dictationContourSignalTarget(DictationPhase.Listening, 0.07f, motionOff = true), 0f)
        assertEquals(0f, dictationContourSignalTarget(DictationPhase.Listening, 0.70f, motionOff = true), 0f)
        assertEquals(0f, dictationContourSignalTarget(DictationPhase.Paused, 0.70f, motionOff = false), 0f)
    }

    private fun assertNotNullAndReturn(shader: android.graphics.RuntimeShader?): android.graphics.RuntimeShader {
        assertNotNull("AGSL shader should compile on API 34", shader)
        return requireNotNull(shader)
    }
}
