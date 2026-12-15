package com.beykus.beygram.ui.screens.chat

import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.data.appearance.GlassQuality
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.theme.BeyGramTokens
import com.beykus.beygram.ui.theme.GraphiteLightTokens
import com.beykus.beygram.ui.theme.LightTokens
import com.beykus.beygram.ui.theme.MinTextContrast
import com.beykus.beygram.ui.theme.contrastRatio
import com.beykus.beygram.ui.theme.surfaceContainerTones
import com.beykus.beygram.ui.theme.toColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraVideoStorageEstimateContrastTest {
    @Test
    fun estimateTextUsesReadableOnSurfaceColorInEveryLightStyle() {
        DesignStyle.entries.forEach { style ->
            listOf(LightTokens, GraphiteLightTokens).forEach { tokens ->
                assertReadable(style, tokens)
            }
        }
    }

    private fun assertReadable(style: DesignStyle, tokens: BeyGramTokens) {
        val design = designFor(style, GlassQuality.Balanced)
        val scheme = tokens.toColorScheme(
            dark = false,
            containers = tokens.surfaceContainerTones(false, design.surfaces.containerTonalStep)
        )
        val foreground = cameraVideoStorageEstimateForeground(scheme)
        val contrast = contrastRatio(foreground, scheme.surface)

        assertEquals("$style uses the panel's on-surface role", scheme.onSurface, foreground)
        assertTrue("$style light text contrast was $contrast", contrast >= MinTextContrast)
    }
}
