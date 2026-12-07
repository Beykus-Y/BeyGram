package com.beykus.beygram.data.update

import java.io.File
import kotlinx.coroutines.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateInstallerReturnTest {
    @Test
    fun ordinaryScreenResumeLeavesInFlightAutomaticCheckRunning() {
        val automaticCheck = Job()
        listOf(UpdateStatus.Idle, UpdateStatus.Checking, UpdateStatus.Current).forEach { status ->
            onInstallerReturn(status) { automaticCheck.cancel() }
            assertTrue(automaticCheck.isActive)
        }
        automaticCheck.complete()
    }

    @Test
    fun onlyInstallerAndPermissionReturnsRequestReconciliation() {
        val release = StableRelease("v11", "11", 11L, "test.apk", 12L, "0".repeat(64), "", "")
        val file = File(release.apkName)
        val observed = mutableListOf<UpdateStatus>()
        listOf(
            UpdateStatus.Ready(release, file),
            UpdateStatus.AwaitingInstaller(release, file),
            UpdateStatus.PermissionRequired(release, file),
        ).forEach { status -> onInstallerReturn(status) { observed += status } }
        assertEquals(
            listOf(UpdateStatus.AwaitingInstaller(release, file), UpdateStatus.PermissionRequired(release, file)),
            observed,
        )
    }
}
