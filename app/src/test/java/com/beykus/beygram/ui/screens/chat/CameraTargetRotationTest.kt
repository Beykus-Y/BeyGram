package com.beykus.beygram.ui.screens.chat

import android.app.Activity
import android.app.Application
import android.view.Surface
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class CameraTargetRotationTest {
    @Test
    fun rapidSwitchesKeepTheWindowRotationBeforeEachNewPreviewAttaches() {
        Robolectric.buildActivity(Activity::class.java).setup().use { activityController ->
            val activity = activityController.get()
            val host = activity.window.decorView
            val windowDisplay = shadowOf(checkNotNull(host.display))
            windowDisplay.setRotation(Surface.ROTATION_90)

            // Before Compose attaches each new view, a Photo → Video → front/rear tap can
            // already start the next bind. Each candidate must see the live host rotation.
            repeat(3) {
                val newPreview = View(activity)
                assertNull(newPreview.display)
                assertEquals(Surface.ROTATION_90, attachmentCameraTargetRotation(host, newPreview))
            }

            windowDisplay.setRotation(Surface.ROTATION_270)
            assertEquals(Surface.ROTATION_270, attachmentCameraTargetRotation(host, View(activity)))
        }
    }
}
