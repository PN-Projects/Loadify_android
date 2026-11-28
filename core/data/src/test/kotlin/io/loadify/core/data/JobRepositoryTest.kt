package io.loadify.core.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.loadify.core.data.db.LoadifyDatabase
import io.loadify.core.data.repository.RoomJobRepository
import io.loadify.core.model.AppError
import io.loadify.core.model.ErrorCode
import io.loadify.core.model.Outcome
import io.loadify.core.model.download.Destination
import io.loadify.core.model.download.JobId
import io.loadify.core.model.download.JobStatus
import io.loadify.core.model.getOrNull
import io.loadify.core.testing.FakeClock
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class JobRepositoryTest {
    private lateinit var db: LoadifyDatabase
    private lateinit var repo: RoomJobRepository
    private val clock = FakeClock()

    @Before
    fun setUp() {
        db = DataFixtures.db()
        repo = RoomJobRepository(db, clock)
    }

    @After
    fun tearDown() = db.close()

    private suspend fun create(i: Int, destination: Destination = Destination.MediaStoreDefault): JobId =
        requireNotNull(repo.create(DataFixtures.job(i, destination = destination)).getOrNull())

    @Test
    fun `create and read back a queued job with its destination and selection`() = runTest {
        val id = create(1, Destination.SafTree("content://tree/x"))
        val job = requireNotNull(repo.get(id))
        job.status shouldBe JobStatus.QUEUED
        job.destination shouldBe Destination.SafTree("content://tree/x")
        job.selection.videoFormatId shouldBe "137"
        job.engineArgs shouldBe listOf("--force-ipv4")
        job.createdAt shouldBe clock.nowMillis()
        job.totalBytes shouldBe 1_000
    }

    @Test
    fun `transitions are compare-and-set and persist errors`() = runTest {
        val id = create(1)
        repo.transition(id, JobStatus.QUEUED, JobStatus.PREPARING, startedAt = 5) shouldBe Outcome.Ok(true)
        repo.transition(id, JobStatus.QUEUED, JobStatus.RUNNING) shouldBe Outcome.Ok(false)
        repo.transition(
            id,
            JobStatus.PREPARING,
            JobStatus.FAILED,
            finishedAt = 9,
            error = AppError.Forbidden(detail = "403"),
            errorLog = "log",
        )
        val failed = requireNotNull(repo.get(id))
        failed.status shouldBe JobStatus.FAILED
        failed.startedAt shouldBe 5
        failed.finishedAt shouldBe 9
        failed.error.shouldBeInstanceOf<AppError.Forbidden>()
        failed.error?.detail shouldBe "403"
        failed.errorLog shouldBe "log"
    }

    @Test
    fun `complete clears errors and records the saved file`() = runTest {
        val id = create(1)
        repo.transition(id, JobStatus.QUEUED, JobStatus.FINALIZING)
        repo.complete(id, JobStatus.FINALIZING, "content://media/1", "Clip.mp4", 4_242, 100) shouldBe Outcome.Ok(true)
        val done = requireNotNull(repo.get(id))
        done.status shouldBe JobStatus.COMPLETED
        done.finalName shouldBe "Clip.mp4"
        done.downloadedBytes shouldBe 4_242
        done.error shouldBe null
        repo.latestCompletedFor("https://youtube.com/watch?v=1")?.id shouldBe id
    }

    @Test
    fun `active flow is ordered by priority then age and excludes finished jobs`() = runTest {
        val a = create(1)
        val b = create(2)
        val c = create(3)
        repo.setPriority(c, 5)
        repo.transition(b, JobStatus.QUEUED, JobStatus.CANCELED, finishedAt = 1)
        repo.observeActive().test {
            awaitItem().map { it.id } shouldBe listOf(c, a)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `reconciler interrupts only in-flight states and staging keeps resumable jobs`() = runTest {
        val ids = (1..6).map { create(it) }
        val states =
            listOf(
                JobStatus.PREPARING,
                JobStatus.RUNNING,
                JobStatus.POST_PROCESSING,
                JobStatus.PAUSED,
                JobStatus.COMPLETED,
                JobStatus.CANCELED,
            )
        ids.zip(states).forEach { (id, s) -> repo.transition(id, JobStatus.QUEUED, s) }
        repo.interruptTransient() shouldBe Outcome.Ok(3)
        repo.byStatus(setOf(JobStatus.INTERRUPTED)).size shouldBe 3
        repo.stagingToKeep() shouldBe setOf("uuid-1", "uuid-2", "uuid-3", "uuid-4")
    }

    @Test
    fun `playlist groups are created atomically`() = runTest {
        val ids =
            requireNotNull(repo.createGroup("Mix", "https://x/pl", (1..5).map { DataFixtures.job(it) }).getOrNull())
        ids.size shouldBe 5
        val groupId = repo.get(ids.first())?.groupId
        (groupId != null) shouldBe true
        ids.all { repo.get(it)?.groupId == groupId } shouldBe true
    }

    @Test
    fun `duplicate uuids are rejected as typed errors, not crashes`() = runTest {
        create(1)
        val second = repo.create(DataFixtures.job(1))
        (second as Outcome.Err).error.code shouldBe ErrorCode.UNKNOWN
    }

    @Test
    fun `100 concurrent enqueues produce exactly 100 rows`() = runTest {
        (1..100).map { i -> async { repo.create(DataFixtures.job(i)) } }.awaitAll()
        repo.byStatus(setOf(JobStatus.QUEUED)).size shouldBe 100
    }
}
