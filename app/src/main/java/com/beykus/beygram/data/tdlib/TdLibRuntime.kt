package com.beykus.beygram.data.tdlib

import java.util.concurrent.ConcurrentHashMap

sealed interface TdLibRuntimeStatus {
    data object Available : TdLibRuntimeStatus
    data class Missing(val reason: String) : TdLibRuntimeStatus
}

data class TdLibAccountHealth(
    val accountId: String,
    val expectedVersion: String,
    val expectedCommitHash: String,
    val observedVersion: String,
    val observedCommitHash: String,
    val versionMatches: Boolean,
    val commitMatches: Boolean,
    val lastError: String? = null,
    val observedAtMillis: Long = System.currentTimeMillis()
) {
    val isHealthy: Boolean
        get() = lastError == null && versionMatches && commitMatches
}

object TdLibRuntime {
    const val EXPECTED_VERSION = "1.8.71"
    const val EXPECTED_COMMIT_HASH = "d18edaa2992e9caf2968d44b5fb8bec52ebd1e66"

    private val accountHealth = ConcurrentHashMap<String, TdLibAccountHealth>()

    fun accountHealth(accountId: String): TdLibAccountHealth? = accountHealth[accountId]

    fun allAccountHealth(): Map<String, TdLibAccountHealth> = accountHealth.toMap()

    fun recordAccountHealth(
        accountId: String,
        version: String?,
        commitHash: String?,
        expectedVersion: String = EXPECTED_VERSION,
        expectedCommitHash: String = EXPECTED_COMMIT_HASH
    ): TdLibAccountHealth {
        val cleanVersion = version?.trim().orEmpty()
        val cleanCommit = commitHash?.trim().orEmpty()
        val entry = TdLibAccountHealth(
            accountId = accountId,
            expectedVersion = expectedVersion,
            expectedCommitHash = expectedCommitHash,
            observedVersion = cleanVersion,
            observedCommitHash = cleanCommit,
            versionMatches = cleanVersion.isNotEmpty() && cleanVersion == expectedVersion,
            commitMatches = cleanCommit.isNotEmpty() && cleanCommit == expectedCommitHash,
            lastError = if (cleanVersion.isEmpty() || cleanCommit.isEmpty()) "Missing runtime version or commit hash" else null
        )
        accountHealth[accountId] = entry
        return entry
    }

    fun recordAccountHealthFailure(
        accountId: String,
        error: Throwable,
        expectedVersion: String = EXPECTED_VERSION,
        expectedCommitHash: String = EXPECTED_COMMIT_HASH
    ): TdLibAccountHealth {
        val entry = TdLibAccountHealth(
            accountId = accountId,
            expectedVersion = expectedVersion,
            expectedCommitHash = expectedCommitHash,
            observedVersion = "",
            observedCommitHash = "",
            versionMatches = false,
            commitMatches = false,
            lastError = error.message?.take(200) ?: error::class.java.simpleName
        )
        accountHealth[accountId] = entry
        return entry
    }

    fun checkJavaBindings(): TdLibRuntimeStatus =
        runCatching {
            Class.forName("org.drinkless.tdlib.Client")
            Class.forName("org.drinkless.tdlib.TdApi")
        }.fold(
            onSuccess = { TdLibRuntimeStatus.Available },
            onFailure = { error ->
                TdLibRuntimeStatus.Missing(
                    reason = error.message ?: "TDLib Java bindings were not found"
                )
            }
        )

    fun checkNativeLibrary(libraryName: String = "tdjni"): TdLibRuntimeStatus =
        runCatching {
            System.loadLibrary(libraryName)
        }.fold(
            onSuccess = { TdLibRuntimeStatus.Available },
            onFailure = { error ->
                TdLibRuntimeStatus.Missing(
                    reason = error.message ?: "Native TDLib library was not loaded"
                )
            }
        )
}
