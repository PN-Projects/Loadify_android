package io.loadify.core.data

import androidx.paging.testing.asSnapshot
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.kotest.matchers.shouldBe
import io.loadify.core.data.db.LoadifyDatabase
import io.loadify.core.data.repository.HistoryFilter
import io.loadify.core.data.repository.RoomHistoryRepository
import io.loadify.core.data.repository.RoomJobRepository
import io.loadify.core.model.download.JobId
import io.loadify.core.model.download.JobStatus
import io.loadify.core.model.getOrNull
import io.loadify.core.model.media.MediaKind
import io.loadify.core.model.media.MediaKind.AUDIO
import io.loadify.core.model.media.MediaKind.VIDEO
import io.loadify.core.testing.FakeClock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HistoryRepositoryTest {
    private lateinit var db: LoadifyDatabase
    private lateinit var jobs: RoomJobRepository
    private lateinit var history: RoomHistoryRepository

    @Before
    fun setUp() {
        db = DataFixtures.db()
        jobs = RoomJobRepository(db, FakeClock())
        history = RoomHistoryRepository(db)
    }

    @After
    fun tearDown() = db.close()

    /** Inserts a finished job. Several rows share timestamps on purpose to exercise the id tie-break. */
    private suspend fun finished(
        i: Int,
        at: Long,
        kind: MediaKind = VIDEO,
        failed: Boolean = false,
        title: String = "Title $i",
    ): JobId {
        val id = requireNotNull(jobs.create(DataFixtures.job(i, kind = kind, title = title)).getOrNull())
        if (failed) {
            jobs.transition(id, JobStatus.QUEUED, JobStatus.FAILED, finishedAt = at)
        } else {
            jobs.transition(id, JobStatus.QUEUED, JobStatus.FINALIZING)
            jobs.complete(id, JobStatus.FINALIZING, "content://m/$i", "f$i.mp4", 10, at)
        }
        return id
    }

    @Test
    fun `keyset pages return every row once, newest first, ties broken by id`() = runTest {
        repeat(250) { i -> finished(i + 1, at = (i / 3).toLong()) }
        val all = history.pages(HistoryFilter.ALL, "").asSnapshot { scrollTo(249) }
        all.size shouldBe 250
        all.map { it.id }.toSet().size shouldBe 250
        val expected = all.sortedWith(
            compareByDescending<io.loadify.core.model.download.DownloadJob> {
                it.finishedAt
            }.thenByDescending { it.id.value },
        )
        all shouldBe expected
    }

    @Test
    fun `filters select by kind and status`() = runTest {
        finished(1, 10, VIDEO)
        finished(2, 11, AUDIO)
        finished(3, 12, VIDEO, failed = true)
        history.pages(HistoryFilter.VIDEO, "").asSnapshot().map { it.id.value } shouldBe listOf(1L)
        history.pages(HistoryFilter.AUDIO, "").asSnapshot().map { it.id.value } shouldBe listOf(2L)
        history.pages(HistoryFilter.FAILED, "").asSnapshot().map { it.id.value } shouldBe listOf(3L)
        history.pages(HistoryFilter.ALL, "").asSnapshot().map { it.id.value } shouldBe listOf(3L, 2L, 1L)
    }

    @Test
    fun `full-text search matches prefixes across title and uploader, operators are inert`() = runTest {
        finished(1, 10, title = "How a lens bends light")
        finished(2, 11, title = "Tide tables explained")
        history.pages(HistoryFilter.ALL, "len").asSnapshot().map { it.title } shouldBe listOf("How a lens bends light")
        history.pages(HistoryFilter.ALL, "uploader 2").asSnapshot().map { it.title } shouldBe
            listOf("Tide tables explained")
        history.pages(HistoryFilter.ALL, "\"OR\" NEAR(").asSnapshot() shouldBe emptyList()
        history.pages(HistoryFilter.ALL, "  ").asSnapshot().size shouldBe 2
    }

    @Test
    fun `recent completed and clear`() = runTest {
        finished(1, 10)
        finished(2, 20)
        finished(3, 30, failed = true)
        history.recentCompleted(3).first().map { it.id.value } shouldBe listOf(2L, 1L)
        requireNotNull(history.clear().getOrNull()).size shouldBe 3
        history.pages(HistoryFilter.ALL, "").asSnapshot() shouldBe emptyList()
    }

    @Test
    fun `search over 10k rows answers in under 50 ms`() = runTest {
        val dao = db.history()
        repeat(10_000) { i -> finished(i + 1, at = i.toLong(), title = if (i % 500 == 0) "Needle $i" else "Hay $i") }
        val statuses = listOf(JobStatus.COMPLETED, JobStatus.FAILED)
        repeat(3) { dao.searchPage("needle*", statuses, MediaKind.entries, Long.MAX_VALUE, Long.MAX_VALUE, 40) }
        val best = (1..5).minOf {
            val start = System.nanoTime()
            dao.searchPage("needle*", statuses, MediaKind.entries, Long.MAX_VALUE, Long.MAX_VALUE, 40)
            (System.nanoTime() - start) / 1_000_000.0
        }
        (best < 50.0) shouldBe true
    }

    /**
     * The exported schema (committed under schemas/) must describe exactly what the entities create:
     * Room stores the schema identity hash in room_master_table. Future migrations add
     * MigrationTestHelper-based tests on a device.
     */
    @Test
    fun `exported schema v1 matches the entities`() {
        val exported = java.io.File("schemas/io.loadify.core.data.db.LoadifyDatabase/1.json").readText()
        val expectedHash = Regex("\"identityHash\": \"([0-9a-f]+)\"").find(exported)?.groupValues?.get(1)
        val cursor = db.openHelper.readableDatabase.query("SELECT identity_hash FROM room_master_table")
        val actualHash = cursor.use { if (it.moveToFirst()) it.getString(0) else null }
        actualHash shouldBe expectedHash
    }
}
