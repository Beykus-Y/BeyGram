package com.beykus.beygram.playback

import java.io.File

/** What a tap on the vocal control should do. The control shows a mode; it is not a blind toggle. */
internal enum class KaraokeSwitch { None, Enable, Disable }

/**
 * The downloaded copy of [key], but only while it is the file the current row actually plays. The stored copy
 * outlives a queue: starting the same track from a new queue holds the provider's original path, so a key alone
 * is not ownership of the audible source.
 */
internal fun playingKaraokeFile(playback: PlaybackState, key: String, files: Map<String, File>): File? {
    val item = playback.item ?: return null
    if (item.key != key) return null
    return files[key]?.takeIf { it.absolutePath == item.path }
}

/**
 * Resolve a tap against the row it was drawn for and the mode the user selected. A stale control for another row,
 * a repeated tap on the mode already playing, or an in-flight request changes nothing.
 */
internal fun karaokeSwitchAction(
    playback: PlaybackState,
    requestedKey: String,
    instrumental: Boolean,
    files: Map<String, File>,
    loading: Boolean,
): KaraokeSwitch {
    if (playback.item?.key != requestedKey) return KaraokeSwitch.None
    val active = playingKaraokeFile(playback, requestedKey, files) != null
    if (instrumental == active) return KaraokeSwitch.None
    if (loading) return KaraokeSwitch.None
    return if (instrumental) KaraokeSwitch.Enable else KaraokeSwitch.Disable
}
