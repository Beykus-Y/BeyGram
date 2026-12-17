package com.beykus.beygram.media.bgmedia

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BgVoxStreamInstrumentedTest {
    @Test
    fun explicitDenoiseHasOneFrameDelayOrClearlyReportsBypassWithoutNativeVox() {
        val requireNative = InstrumentationRegistry.getArguments().getString("bgVoxRequireNative") == "true"
        for (rate in listOf(16_000, 48_000)) {
            BgVoxStream.open(rate, BgVoxStream.Mode.CalibratedDenoise).use { session ->
                val input = ShortArray(session.frameSamples)
                input[1] = 12_345
                input[input.lastIndex] = -23_456
                val original = input.copyOf()
                val output = ShortArray(input.size)
                session.process(input, output)
                if (session.activeMode == BgVoxStream.Mode.Bypass) {
                    assertFalse("Expected BG Vox JNI in this NDK build", requireNative)
                    assertEquals(0, session.latencyMs)
                    assertArrayEquals(original, output)
                    assertFalse(session.learnNoise(input))
                } else {
                    assertEquals(10, session.latencyMs)
                    assertArrayEquals(ShortArray(input.size), output)
                    val silence = ShortArray(input.size)
                    session.process(silence, output)
                    assertArrayEquals(original, output)
                    assertTrue(session.learnNoise(silence))
                    session.reset()
                    session.process(input, input)
                    assertArrayEquals(silence, input)
                }
            }
        }
    }
}
