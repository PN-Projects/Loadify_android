package io.loadify.core.algo.job

import io.loadify.core.model.download.JobStatus
import io.loadify.core.model.download.JobStatus.CANCELED
import io.loadify.core.model.download.JobStatus.COMPLETED
import io.loadify.core.model.download.JobStatus.FAILED
import io.loadify.core.model.download.JobStatus.FINALIZING
import io.loadify.core.model.download.JobStatus.INTERRUPTED
import io.loadify.core.model.download.JobStatus.PAUSED
import io.loadify.core.model.download.JobStatus.POST_PROCESSING
import io.loadify.core.model.download.JobStatus.PREPARING
import io.loadify.core.model.download.JobStatus.QUEUED
import io.loadify.core.model.download.JobStatus.RUNNING
import java.util.EnumMap

/**
 * The job lifecycle as one pure, exhaustively tested function. Every legal `(state, event)` pair is an
 * entry in [TABLE]; everything else is illegal and returns null, so callers can never invent a
 * transition. Lookups are O(1) (enum-keyed maps).
 *
 * ```
 * QUEUED ─► PREPARING ─► RUNNING ─► POST_PROCESSING ─► FINALIZING ─► COMPLETED
 *              └──────────┴──────────────┴─────────────────┴──► FAILED
 * PAUSED / INTERRUPTED ─(resume)─► QUEUED;  FAILED ─(retry)─► QUEUED;  any non-terminal ─► CANCELED
 * ```
 */
object JobStateMachine {

    private val TABLE: Map<JobStatus, Map<JobEvent, JobStatus>> = EnumMap<JobStatus, Map<JobEvent, JobStatus>>(
        JobStatus::class.java,
    ).apply {
        put(
            QUEUED,
            mapOf(
                JobEvent.START to PREPARING,
                JobEvent.PAUSE to PAUSED,
                JobEvent.CANCEL to CANCELED,
                JobEvent.FAIL to FAILED,
            ),
        )
        put(PREPARING, inFlight(JobEvent.ENGINE_STARTED to RUNNING, JobEvent.FINALIZE to FINALIZING))
        put(RUNNING, inFlight(JobEvent.POST_PROCESS to POST_PROCESSING, JobEvent.FINALIZE to FINALIZING))
        put(POST_PROCESSING, inFlight(JobEvent.FINALIZE to FINALIZING))
        // Pausing while finalizing means "the destination failed, pick another"; the staged file is kept.
        put(FINALIZING, inFlight(JobEvent.COMPLETE to COMPLETED))
        put(PAUSED, mapOf(JobEvent.RESUME to QUEUED, JobEvent.CANCEL to CANCELED))
        put(INTERRUPTED, mapOf(JobEvent.RESUME to QUEUED, JobEvent.CANCEL to CANCELED, JobEvent.PAUSE to PAUSED))
        put(FAILED, mapOf(JobEvent.RETRY to QUEUED))
        put(COMPLETED, emptyMap())
        put(CANCELED, emptyMap())
    }

    /** In-flight states share pause/cancel/fail/interrupt, plus their own forward edges. */
    private fun inFlight(vararg forward: Pair<JobEvent, JobStatus>): Map<JobEvent, JobStatus> = mapOf(
        JobEvent.FAIL to FAILED,
        JobEvent.PAUSE to PAUSED,
        JobEvent.CANCEL to CANCELED,
        JobEvent.INTERRUPT to INTERRUPTED,
        *forward,
    )

    /** The next state, or null when [event] is not allowed in [state]. O(1). */
    fun next(state: JobStatus, event: JobEvent): JobStatus? = TABLE[state]?.get(event)

    fun isAllowed(state: JobStatus, event: JobEvent): Boolean = next(state, event) != null
}
