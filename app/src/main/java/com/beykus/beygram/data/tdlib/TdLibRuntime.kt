package com.beykus.beygram.data.tdlib

sealed interface TdLibRuntimeStatus {
    data object Available : TdLibRuntimeStatus
    data class Missing(val reason: String) : TdLibRuntimeStatus
}

data class TdLibRuntimeHealth(
    val version: String,
    val commitHash: String
)

object TdLibRuntime {
    @Volatile
    var lastObservedHealth: TdLibRuntimeHealth? = null
        internal set

    fun recordObservedHealth(version: String?, commitHash: String?) {
        val cleanVersion = version?.trim().orEmpty()
        val cleanCommit = commitHash?.trim().orEmpty()
        if (cleanVersion.isEmpty() && cleanCommit.isEmpty()) return
        lastObservedHealth = TdLibRuntimeHealth(cleanVersion, cleanCommit)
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
