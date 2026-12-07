package com.beykus.beygram.data.update

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class UpdateStateStoreHandoffTest {
    @Test
    fun installerRecordMustBeCommittedAndFailedWriteKeepsEarlierRecord() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val backing = application.getSharedPreferences("test_ota_handoff", Context.MODE_PRIVATE)
        val prefs = CommitProbe(backing)
        val context = object : ContextWrapper(application) {
            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs
        }
        val store = UpdateStateStore(context)
        val previous = artifact(10)
        val next = artifact(11)

        assertTrue(store.recordHandoffBeforeLaunch(previous))
        assertEquals(1, prefs.commits)
        assertEquals(previous, store.handoff())

        prefs.failCommit = true
        assertFalse(store.recordHandoffBeforeLaunch(next))
        assertEquals(2, prefs.commits)
        assertEquals(previous, store.handoff())

        prefs.failCommit = false
        assertTrue(store.recordHandoffBeforeLaunch(next))
        assertEquals(3, prefs.commits)
        assertEquals(next, UpdateStateStore(context).handoff())
    }

    private fun artifact(version: Long): StoredApk {
        val name = "test-$version.apk"
        return StoredApk(StableRelease("v$version", "$version", version, name, 12, "0".repeat(64), "", ""), name)
    }

    private class CommitProbe(private val backing: SharedPreferences) : SharedPreferences by backing {
        var commits = 0
        var failCommit = false

        override fun edit(): SharedPreferences.Editor {
            val delegate = backing.edit()
            return object : SharedPreferences.Editor by delegate {
                override fun putString(key: String?, value: String?): SharedPreferences.Editor {
                    delegate.putString(key, value)
                    return this
                }

                override fun commit(): Boolean {
                    commits++
                    if (!failCommit) return delegate.commit()
                    // Model an unsuccessful disk write after SharedPreferences already applied it in memory.
                    delegate.apply()
                    return false
                }
            }
        }
    }
}
