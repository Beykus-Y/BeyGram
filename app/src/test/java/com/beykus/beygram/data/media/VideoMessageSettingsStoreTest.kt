package com.beykus.beygram.data.media

import android.app.Application
import android.content.Context
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class VideoMessageSettingsStoreTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val preferences get() = app.getSharedPreferences("video-message-settings", Context.MODE_PRIVATE)

    @Before
    fun clearSettings() {
        preferences.edit().clear().commit()
    }

    @Test
    fun missingOptInPreferenceUsesLegacyDefault() {
        assertFalse(VideoMessageSettingsStore(app).settings.value.gpuVideoNotesEnabled)
    }

    @Test
    fun explicitOptInSurvivesStoreReload() {
        VideoMessageSettingsStore(app).updateSettings { it.copy(gpuVideoNotesEnabled = true) }

        assertTrue(VideoMessageSettingsStore(app).settings.value.gpuVideoNotesEnabled)
    }
}
