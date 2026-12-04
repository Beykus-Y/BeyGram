package com.beykus.beygram.ui.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.beykus.beygram.data.appearance.DesignStyle
import com.beykus.beygram.ui.design.designFor
import com.beykus.beygram.ui.screens.music.SettingsChip
import com.beykus.beygram.ui.screens.playback.SoundChip
import com.beykus.beygram.ui.theme.BeyGramTheme
import com.beykus.beygram.ui.theme.BeyGramTokens
import com.beykus.beygram.ui.theme.DarkTokens
import com.beykus.beygram.ui.theme.LightTokens
import com.beykus.beygram.ui.theme.contrastRatio
import com.beykus.beygram.ui.theme.withOverrides
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h780dp-xhdpi", application = Application::class)
class MusicAccentContrastRenderTest {
    @get:Rule val compose = createComposeRule()

    @Test fun light() = verify(LightTokens, false, DesignStyle.Default, "light")
    @Test fun dark() = verify(DarkTokens, true, DesignStyle.Default, "dark")
    @Test fun signaturePinkDark() = verify(DarkTokens.withOverrides(0xFFD6336C.toInt(), null, dark = true), true, DesignStyle.Signature, "signature-pink-dark")

    private fun verify(tokens: BeyGramTokens, dark: Boolean, style: DesignStyle, name: String) {
        compose.setContent {
            BeyGramTheme(darkTheme = dark, tokens = tokens, design = designFor(style)) {
                Surface(color = tokens.surface) {
                    Column(Modifier.padding(16.dp)) {
                        SettingsChip("Settings selected", true) { }
                        SettingsChip("Settings unselected", false) { }
                        SoundChip("Sound selected", true, true) { }
                        SoundChip("Sound unselected", false, true) { }
                    }
                }
            }
        }
        assertEquals(tokens.onAccent, textColor("Settings selected"))
        assertEquals(tokens.onAccent, textColor("Sound selected"))
        assertEquals(tokens.text, textColor("Settings unselected"))
        assertEquals(tokens.text, textColor("Sound unselected"))
        println("$name: accent=${tokens.accent}, old=${tokens.accentInk}, new=${tokens.onAccent}, oldRatio=${contrastRatio(tokens.accentInk, tokens.accent)}, newRatio=${contrastRatio(tokens.onAccent, tokens.accent)}")
        assertTrue(contrastRatio(tokens.onAccent, tokens.accent) >= 4.5f)
        System.getenv("BEYGRAM_MUSIC_CONTRAST_CAPTURE_DIR")?.let { dir ->
            compose.onRoot().captureRoboImage(File(dir, "$name.png").also { it.parentFile?.mkdirs() })
        }
    }

    private fun textColor(label: String): Color {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(label).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single().layoutInput.style.color
    }
}
