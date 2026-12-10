package com.beykus.beygram.ui.screens.chat

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.R
import com.beykus.beygram.domain.model.MediaKind
import com.beykus.beygram.domain.model.OutgoingMedia
import com.beykus.beygram.ui.theme.BeyGramTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-rUS-w320dp-h760dp-xhdpi", application = Application::class)
class AttachmentVideoQualityPanelTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun showsThePreparedResolutionSeparatelyAndHidesItWhenSelectingOriginal() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val source = OutgoingMedia(
            path = "/fixture/camera.mp4",
            fileName = "camera.mp4",
            mimeType = "video/mp4",
            kind = MediaKind.Video,
            width = 2160,
            height = 3840,
            size = 25_000_000L,
            durationSeconds = 20
        )
        val compressed = source.copy(path = "/fixture/compressed.mp4", width = 720, height = 1280, size = 4_000_000L)
        var preparation by mutableStateOf(MediaPreparation(prepared = compressed))
        compose.setContent {
            BeyGramTheme {
                MediaQualityPanel(
                    item = source,
                    preparation = preparation,
                    enabled = true,
                    onModeSelected = { preparation = MediaPreparation(mode = it) },
                    onDeliverySelected = {},
                    onCancel = {},
                    onRetry = {}
                )
            }
        }

        val input = context.getString(R.string.composer_quality_resolution, 2160, 3840)
        val output = context.getString(R.string.composer_quality_resolution, 720, 1280)
        val sourceText = context.getString(R.string.composer_quality_source, input)
        val resultText = context.getString(R.string.composer_quality_actual, output)
        val warning = context.getString(R.string.composer_quality_delivery_media_hint)
        compose.onNodeWithText(sourceText, substring = true).assertExists()
        compose.onNodeWithText(resultText, substring = true).assertExists()
        compose.onNodeWithText(warning).assertExists()

        val original = MediaQualityMode.Original
        val label = context.getString(original.labelRes())
        val subtitle = context.getString(original.shortDescriptionRes(MediaQualityKind.Video))
        compose.onNodeWithContentDescription("${source.fileName}, $label, $subtitle").performClick()

        compose.onNodeWithText(sourceText, substring = true).assertExists()
        compose.onNodeWithText(resultText, substring = true).assertDoesNotExist()
        compose.onNodeWithText(warning).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.composer_quality_video_original_desc)).assertExists()
    }
}
