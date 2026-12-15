package com.beykus.beygram.data.media.camera

import androidx.camera.core.CameraInfo
import androidx.camera.core.SessionConfig

internal enum class CameraSessionSupport {
    Supported, Unsupported, Unknown
}

/** CameraX evaluates the full session, with both preview and output already selected. */
internal object CameraCapabilities {
    fun sessionSupport(config: SessionConfig, info: () -> CameraInfo): CameraSessionSupport =
        sessionSupport { info().isSessionConfigSupported(config) }
}

internal fun sessionSupport(query: () -> Boolean): CameraSessionSupport =
    try {
        if (query()) CameraSessionSupport.Supported else CameraSessionSupport.Unsupported
    } catch (_: IllegalArgumentException) {
        CameraSessionSupport.Unsupported
    } catch (_: UnsupportedOperationException) {
        CameraSessionSupport.Unknown
    } catch (_: IllegalStateException) {
        CameraSessionSupport.Unknown
    }

/** At most one attempt per candidate. An unknown config can use only a conservative baseline. */
internal fun <T, R : Any> selectCameraSession(
    candidates: Sequence<T>,
    supported: (T) -> CameraSessionSupport,
    allowUnknown: (T) -> Boolean,
    bind: (T, CameraSessionSupport) -> R?
): R? {
    for (candidate in candidates) {
        val support = supported(candidate)
        if (support == CameraSessionSupport.Unsupported) continue
        if (support == CameraSessionSupport.Unknown && !allowUnknown(candidate)) continue
        bind(candidate, support)?.let { return it }
    }
    return null
}
