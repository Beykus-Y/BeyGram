package com.beykus.beygram.ui.speech

import androidx.annotation.StringRes
import com.beykus.beygram.R
import com.beykus.beygram.data.speech.SpeechError

/**
 * The text for a failure raised while fetching a speech pack.
 *
 * [SpeechError.Network] means the device has no internet-capable network at all, while
 * [SpeechError.MeteredNetwork] means the connection itself is fine but the user's
 * "unmetered networks only" download limit rejected it. They must not share a message:
 * the first asks for any connection, the second asks for an unmetered one. Android's
 * `NET_CAPABILITY_NOT_METERED` is not limited to Wi-Fi (Ethernet and some VPNs qualify),
 * so the second message offers Wi-Fi as an example instead of promising it.
 *
 * Returns `null` for reasons owned by a specific surface (recognition, model, audio).
 */
@get:StringRes
internal val SpeechError.downloadFailureText: Int?
    get() = when (this) {
        SpeechError.Network -> R.string.bg_speech_network
        SpeechError.MeteredNetwork -> R.string.bg_speech_metered_network
        SpeechError.Storage -> R.string.bg_speech_storage
        SpeechError.Integrity, SpeechError.ModelIncompatible -> R.string.bg_speech_corrupt
        SpeechError.Download -> R.string.bg_speech_download_error
        else -> null
    }
