package com.beykus.beygram.ui.screens.stories

import android.app.Application
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import com.beykus.beygram.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class StoryProgressRowTest {
    @get:Rule val compose = createComposeRule()

    @Test fun accessibilityProgressTracksCurrentSegmentAndClampsAtItsBoundaries() {
        val progress = mutableFloatStateOf(-0.2f)
        compose.setContent { StoryProgressRow(count = 3, index = 1) { progress.floatValue } }

        val description = RuntimeEnvironment.getApplication().getString(R.string.stories_progress, 2, 3)
        val row = compose.onNodeWithContentDescription(description)
        row.assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo,
            ProgressBarRangeInfo(1f / 3f, 0f..1f)))

        compose.runOnIdle { progress.floatValue = 0.25f }
        row.assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo,
            ProgressBarRangeInfo(1.25f / 3f, 0f..1f)))

        compose.runOnIdle { progress.floatValue = 1.2f }
        row.assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo,
            ProgressBarRangeInfo(2f / 3f, 0f..1f)))
    }
}
