package com.beykus.beygram

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.beykus.beygram.security.AppLockActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Protects the launcher, sharing and lock boundaries using the variant's merged Android manifest. */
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
        assertEquals(BuildConfig.APPLICATION_ID, entry.packageName)
        assertEquals(R.mipmap.ic_launcher, entry.applicationInfo.icon)
        val metadata = app.packageManager.getActivityInfo(
            ComponentName(app.packageName, entry.name),
            PackageManager.ComponentInfoFlags.of(PackageManager.GET_META_DATA.toLong()),
        ).metaData
        // Android discovers the Direct Share targets on the launcher entry. A future alias must carry this metadata.
        assertEquals(R.xml.sharing_shortcuts, metadata?.getInt("android.app.shortcuts"))
    }

    @Test
    fun telegramLinksAndSharesStillTargetMainActivityWithoutExportingAppLock() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val pm = app.packageManager
        val main = MainActivity::class.java.name
        val expected = listOf(main)

        fun findRoutes(intent: Intent): List<String> = pm.queryIntentActivities(
            intent.setPackage(app.packageName),
            PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
        ).map { it.activityInfo.name }

        fun view(uri: String): Intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri))
            .addCategory(Intent.CATEGORY_BROWSABLE)

        assertEquals(expected, findRoutes(view("https://t.me/beygram")))
        assertEquals(expected, findRoutes(view("https://telegram.me/beygram")))
        assertEquals(expected, findRoutes(view("tg://resolve?domain=beygram")))
        assertTrue(findRoutes(view("https://t.me.example.org/beygram")).isEmpty())

        assertEquals(expected, findRoutes(Intent(Intent.ACTION_SEND).setType("text/plain")))
        assertEquals(expected, findRoutes(Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/jpeg")))

        // Existing explicit notifications and shortcut intents target this activity by component, not launcher label.
        val mainInfo = pm.getActivityInfo(ComponentName(app, MainActivity::class.java), PackageManager.ComponentInfoFlags.of(0))
        assertTrue(mainInfo.enabled)
        val lock = pm.getActivityInfo(ComponentName(app, AppLockActivity::class.java), PackageManager.ComponentInfoFlags.of(0))
        assertTrue(lock.enabled)
        assertFalse(lock.exported)
    }
}
