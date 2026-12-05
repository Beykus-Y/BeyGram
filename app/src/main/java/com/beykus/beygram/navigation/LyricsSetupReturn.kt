package com.beykus.beygram.navigation

internal data class LyricsSetupReturnDestination(
    val routeName: String,
    val reopenPlayer: Boolean,
)

/** Return from local speech setup to the screen that owned the selected lyrics track. */
internal fun lyricsSetupReturnDestination(
    openedFromPlayer: Boolean,
    returnRouteName: String,
    settingsRouteName: String,
    speechSettingsRouteName: String,
): LyricsSetupReturnDestination {
    val validReturn = returnRouteName.isNotBlank() && returnRouteName != speechSettingsRouteName
    return if (openedFromPlayer && validReturn) {
        LyricsSetupReturnDestination(returnRouteName, reopenPlayer = true)
    } else {
        LyricsSetupReturnDestination(settingsRouteName, reopenPlayer = false)
    }
}
