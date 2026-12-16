package com.beykus.beygram.data.appearance

import android.app.Application
import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class WelcomeHistoryTest {
    private val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("test_intro", Context.MODE_PRIVATE)

    @Test fun cleanInstallNeverReceivesItsOwnReleaseAnnouncement() {
        val first = WelcomeHistory(prefs, 100, 100)
        assertTrue(first.needsIntroduction)
        assertFalse(first.hasNews)
        assertTrue(WelcomeHistory(prefs, 100, 100).needsIntroduction)
        first.finishIntroduction()
        val patch = WelcomeHistory(prefs, 100, 200)
        assertFalse(patch.needsIntroduction)
        assertFalse(patch.hasNews)
    }

    @Test fun upgradeFromBeforeThisFeatureShowsOnceAndDoesNotRegressOnRollback() {
        val upgrade = WelcomeHistory(prefs, 100, 500, 2)
        assertFalse(upgrade.needsIntroduction)
        assertTrue(upgrade.hasNews)
        upgrade.acknowledge()
        WelcomeHistory(prefs, 100, 600, 1).acknowledge()
        assertFalse(WelcomeHistory(prefs, 100, 700, 2).hasNews)
        assertTrue(WelcomeHistory(prefs, 100, 800, 3).hasNews)
    }

    @Test fun unknownInstallAndUpdateBeforeFinishingIntroDoNotDoublePrompt() {
        val intro = WelcomeHistory(prefs, 0, 0, 1)
        assertFalse(intro.hasNews)
        val after = WelcomeHistory(prefs, 100, 400, 2)
        assertFalse(after.hasNews)
        after.finishIntroduction()
        assertFalse(WelcomeHistory(prefs, 100, 400, 2).hasNews)
    }
}
