package com.beykus.beygram.ui.screens.chat

import androidx.camera.core.CameraUnavailableException
import com.beykus.beygram.data.media.camera.CameraSessionSupport
import java.util.concurrent.CancellationException

/** Prefer CameraX's verified preview+recording stabilization combination, then retry without it. */
internal object CameraVideoStabilizationPolicy {
    fun attempts(): List<Boolean> = listOf(true, false)

    /** Unknown support may use only the existing compact, unstabilized fallback. */
    fun allowsUnknown(
        isCompactProfile: Boolean,
        stabilizationEnabled: Boolean
    ): Boolean = isCompactProfile && !stabilizationEnabled
}

internal enum class CameraVideoAttemptStage {
    CandidateCreation,
    SessionSupport,
    Bind
}

/**
 * Materializes stabilization candidates independently so a CameraX configuration exception for
 * the opt-in candidate cannot prevent construction of the original unstabilized candidate.
 * Cancellation and non-camera failures are deliberately propagated.
 */
internal fun <T> cameraVideoCandidates(
    create: (stabilizationEnabled: Boolean) -> T,
    onRecoverableFailure: (Boolean, CameraVideoAttemptStage, Exception) -> Unit = { _, _, _ -> }
): Sequence<T> = sequence {
    for (stabilizationEnabled in CameraVideoStabilizationPolicy.attempts()) {
        val candidate = try {
            create(stabilizationEnabled)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Exception) {
            if (!failure.isRecoverableCameraVideoFailure()) throw failure
            onRecoverableFailure(stabilizationEnabled, CameraVideoAttemptStage.CandidateCreation, failure)
            continue
        }
        yield(candidate)
    }
}

/** Keeps both stabilization attempts on the exact same requested profile. */
internal fun <P, T> cameraVideoCandidatesForProfile(
    profile: P,
    create: (profile: P, stabilizationEnabled: Boolean) -> T,
    onRecoverableFailure: (Boolean, CameraVideoAttemptStage, Exception) -> Unit = { _, _, _ -> }
): Sequence<T> = cameraVideoCandidates(
    create = { stabilizationEnabled -> create(profile, stabilizationEnabled) },
    onRecoverableFailure = onRecoverableFailure
)

/** A failed capability query is unknown for the baseline and never evidence for stabilization. */
internal fun cameraVideoSessionSupport(
    query: () -> Boolean,
    onRecoverableFailure: (CameraVideoAttemptStage, Exception) -> Unit = { _, _ -> }
): CameraSessionSupport = try {
    if (query()) CameraSessionSupport.Supported else CameraSessionSupport.Unsupported
} catch (cancellation: CancellationException) {
    throw cancellation
} catch (failure: IllegalArgumentException) {
    onRecoverableFailure(CameraVideoAttemptStage.SessionSupport, failure)
    CameraSessionSupport.Unsupported
} catch (failure: UnsupportedOperationException) {
    onRecoverableFailure(CameraVideoAttemptStage.SessionSupport, failure)
    CameraSessionSupport.Unknown
} catch (failure: CameraUnavailableException) {
    onRecoverableFailure(CameraVideoAttemptStage.SessionSupport, failure)
    CameraSessionSupport.Unknown
} catch (failure: IllegalStateException) {
    onRecoverableFailure(CameraVideoAttemptStage.SessionSupport, failure)
    CameraSessionSupport.Unknown
}

internal fun Exception.isRecoverableCameraVideoFailure(): Boolean =
    this is IllegalArgumentException || this is IllegalStateException ||
        this is UnsupportedOperationException || this is CameraUnavailableException

internal fun <T : Any> cameraVideoBindCandidate(
    stabilizationEnabled: Boolean,
    bind: () -> T,
    onRecoverableFailure: (CameraVideoAttemptStage, Exception) -> Unit = { _, _ -> }
): T? = try {
    bind()
} catch (cancellation: CancellationException) {
    throw cancellation
} catch (failure: Exception) {
    if (!failure.isRecoverableCameraVideoFailure()) throw failure
    onRecoverableFailure(CameraVideoAttemptStage.Bind, failure)
    null
}
