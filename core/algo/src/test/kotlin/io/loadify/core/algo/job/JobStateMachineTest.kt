package io.loadify.core.algo.job

import io.kotest.matchers.shouldBe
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
import org.junit.jupiter.api.Test

/** Every (state, event) pair is checked against the spec diagram. */
class JobStateMachineTest {

    /** The spec, written out independently of the implementation's table. */
    private val expected: Map<Pair<JobStatus, JobEvent>, JobStatus> = buildMap {
        put(QUEUED to JobEvent.START, PREPARING)
        put(QUEUED to JobEvent.PAUSE, PAUSED)
        put(QUEUED to JobEvent.CANCEL, CANCELED)
        put(QUEUED to JobEvent.FAIL, FAILED)
        for (s in listOf(PREPARING, RUNNING, POST_PROCESSING, FINALIZING)) {
            put(s to JobEvent.FAIL, FAILED)
            put(s to JobEvent.PAUSE, PAUSED)
            put(s to JobEvent.CANCEL, CANCELED)
            put(s to JobEvent.INTERRUPT, INTERRUPTED)
        }
        put(PREPARING to JobEvent.ENGINE_STARTED, RUNNING)
        put(PREPARING to JobEvent.FINALIZE, FINALIZING)
        put(RUNNING to JobEvent.POST_PROCESS, POST_PROCESSING)
        put(RUNNING to JobEvent.FINALIZE, FINALIZING)
        put(POST_PROCESSING to JobEvent.FINALIZE, FINALIZING)
        put(FINALIZING to JobEvent.COMPLETE, COMPLETED)
        put(PAUSED to JobEvent.RESUME, QUEUED)
        put(PAUSED to JobEvent.CANCEL, CANCELED)
        put(INTERRUPTED to JobEvent.RESUME, QUEUED)
        put(INTERRUPTED to JobEvent.CANCEL, CANCELED)
        put(INTERRUPTED to JobEvent.PAUSE, PAUSED)
        put(FAILED to JobEvent.RETRY, QUEUED)
    }

    @Test
    fun `every state-event pair matches the spec, everything else is illegal`() {
        for (state in JobStatus.entries) {
            for (event in JobEvent.entries) {
                JobStateMachine.next(state, event) shouldBe expected[state to event]
                JobStateMachine.isAllowed(state, event) shouldBe (expected[state to event] != null)
            }
        }
    }

    @Test
    fun `terminal states stay terminal except retry from FAILED`() {
        for (event in JobEvent.entries) {
            JobStateMachine.next(COMPLETED, event) shouldBe null
            JobStateMachine.next(CANCELED, event) shouldBe null
            if (event != JobEvent.RETRY) JobStateMachine.next(FAILED, event) shouldBe null
        }
    }

    @Test
    fun `any non-terminal state can be cancelled`() {
        JobStatus.entries.filterNot { it.isTerminal }.forEach {
            JobStateMachine.next(it, JobEvent.CANCEL) shouldBe
                CANCELED
        }
    }
}
