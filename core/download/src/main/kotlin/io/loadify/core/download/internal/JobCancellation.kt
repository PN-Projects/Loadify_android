package io.loadify.core.download.internal

import kotlinx.coroutines.CancellationException

/** Why a running job's coroutine is being cancelled. */
internal enum class CancelReason {
    PAUSE,
    CANCEL,

    /** Lost Wi-Fi under Wi-Fi-only, or offline. Resumes automatically. */
    NETWORK,

    /** Android's dataSync foreground-service time limit (Android 15+). Resumes on user action. */
    SYSTEM_TIMEOUT,
}

/** Carries [reason] through structured cancellation to the runner's cleanup. */
internal class JobCancellation(val reason: CancelReason) : CancellationException("job ${reason.name.lowercase()}")
