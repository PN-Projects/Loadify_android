package io.loadify.core.algo.job

/** Everything that can happen to a job. */
enum class JobEvent {
    /** The scheduler picked the job; constraints and staging are being prepared. */
    START,

    /** The engine reported its first progress. */
    ENGINE_STARTED,

    /** Merge / convert / embed began. */
    POST_PROCESS,

    /** The engine finished; the file is being copied to its destination. */
    FINALIZE,

    COMPLETE,
    FAIL,

    /** User pause, or a destination problem the user must fix ("Pick a new location"). */
    PAUSE,

    /** Back to the queue from PAUSED or INTERRUPTED. */
    RESUME,

    CANCEL,

    /** Process death, lost Wi-Fi under Wi-Fi-only, Android's foreground-service timeout. */
    INTERRUPT,

    /** Manual retry of a FAILED job. */
    RETRY,
}
