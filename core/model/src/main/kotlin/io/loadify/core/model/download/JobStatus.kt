package io.loadify.core.model.download

/**
 * Job lifecycle. Stored by [name] in `download_job.status`.
 *
 * [RUNNING] is the "Downloading" state shown to users.
 */
enum class JobStatus {
    QUEUED,
    PREPARING,
    RUNNING,
    POST_PROCESSING,
    FINALIZING,
    PAUSED,
    INTERRUPTED,
    COMPLETED,
    FAILED,
    CANCELED,
    ;

    /** No transitions out except Retry (FAILED -> QUEUED) and "Download again" (new job). */
    val isTerminal: Boolean get() = this == COMPLETED || this == FAILED || this == CANCELED

    /** The engine process is (or should be) alive in these states. */
    val isInFlight: Boolean get() = this == PREPARING || this == RUNNING || this == POST_PROCESSING ||
        this == FINALIZING

    /** Staging data must be kept: the job can continue later. */
    val keepsStaging: Boolean get() = !isTerminal

    companion object {
        /** States shown on the Active screen. */
        val ACTIVE: Set<JobStatus> = setOf(QUEUED, PREPARING, RUNNING, POST_PROCESSING, FINALIZING, PAUSED, INTERRUPTED)

        /** States in flight when the process died; the reconciler moves them to [INTERRUPTED]. */
        val TRANSIENT: Set<JobStatus> = setOf(PREPARING, RUNNING, POST_PROCESSING, FINALIZING)
    }
}
