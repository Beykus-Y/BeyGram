package com.beykus.beygram.playback

/** Main queue identity, kept separate from whether it is temporarily paused for the preview. */
internal data class PreviewPlaybackOwner(
    val appAccountId: String?,
    val itemAccountId: String?,
    val itemKey: String?,
    val occurrenceId: String?,
    val queueIndex: Int,
    val manualSkips: Long,
) {
    companion object {
        fun from(state: PlaybackState, appAccountId: String?, manualSkips: Long) = PreviewPlaybackOwner(
            appAccountId = appAccountId,
            itemAccountId = state.item?.accountId,
            itemKey = state.item?.key,
            occurrenceId = state.item?.occurrenceId,
            queueIndex = state.queueIndex,
            manualSkips = manualSkips,
        )
    }
}

/** A media callback and a resume both require the same queue occurrence and the same provider login. */
internal data class ProviderPreviewOwner(val playback: PreviewPlaybackOwner, val providerGeneration: Long) {
    fun matches(current: PreviewPlaybackOwner, generation: Long?): Boolean =
        current == playback && generation == providerGeneration
}
