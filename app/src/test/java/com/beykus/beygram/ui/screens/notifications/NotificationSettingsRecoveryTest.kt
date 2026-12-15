package com.beykus.beygram.ui.screens.notifications

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.provider.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class NotificationSettingsRecoveryTest {
    @Test fun directChannelRoutePreservesPackageAndChannel() {
        val context = routes { }
        assertTrue(openAndroidNotificationSettings(context, "messages"))
        val intent = context.launched.single()
        assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, intent.action)
        assertEquals(context.packageName, intent.getStringExtra(Settings.EXTRA_APP_PACKAGE))
        assertEquals("messages", intent.getStringExtra(Settings.EXTRA_CHANNEL_ID))
    }

    @Test fun missingChannelRouteFallsBackToAppNotifications() {
        val context = routes { intent ->
            if (intent.action == Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS) throw ActivityNotFoundException()
        }
        assertTrue(openAndroidNotificationSettings(context, "messages"))
        assertEquals(
            listOf(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, Settings.ACTION_APP_NOTIFICATION_SETTINGS),
            context.launched.map { it.action },
        )
        assertEquals(context.packageName, context.launched.last().getStringExtra(Settings.EXTRA_APP_PACKAGE))
    }

    @Test fun unavailableAppNotificationRouteOpensThisAppsDetails() {
        val context = routes { intent ->
            if (intent.action == Settings.ACTION_APP_NOTIFICATION_SETTINGS) throw SecurityException()
        }
        assertTrue(openAndroidNotificationSettings(context))
        assertEquals(
            listOf(Settings.ACTION_APP_NOTIFICATION_SETTINGS, Settings.ACTION_APPLICATION_DETAILS_SETTINGS),
            context.launched.map { it.action },
        )
        assertEquals("package:${context.packageName}", context.launched.last().dataString)
    }

    @Test fun ifAllDestinationsFailTheScreenCanShowAnExplicitError() {
        val context = routes { throw ActivityNotFoundException() }
        assertFalse(openAndroidNotificationSettings(context, "messages"))
        assertEquals(3, context.launched.size)
    }

    private fun routes(start: (Intent) -> Unit) = RecordingContext(RuntimeEnvironment.getApplication(), start)

    private class RecordingContext(base: Context, private val start: (Intent) -> Unit) : ContextWrapper(base) {
        val launched = mutableListOf<Intent>()

        override fun startActivity(intent: Intent) {
            launched += intent
            start(intent)
        }
    }
}
