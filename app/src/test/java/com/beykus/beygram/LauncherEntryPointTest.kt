package com.beykus.beygram

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Protects the current default launcher entry point using the variant's merged Android manifest. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LauncherEntryPointTest {
    @Test
    fun onlyMainActivityIsAnEnabledExportedLauncherEntryOnFreshInstall() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val launcher = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(app.packageName)
        val activities = app.packageManager
            .queryIntentActivities(launcher, PackageManager.ResolveInfoFlags.of(0))
            .map { it.activityInfo }

        assertEquals(listOf(MainActivity::class.java.name), activities.map { it.name })
        val entry = activities.single()
        assertTrue(entry.enabled)
        assertTrue(entry.exported)
    }
}
