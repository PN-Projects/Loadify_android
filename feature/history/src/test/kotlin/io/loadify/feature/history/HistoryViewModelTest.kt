package io.loadify.feature.history

import androidx.lifecycle.SavedStateHandle
import androidx.paging.testing.asSnapshot
import app.cash.turbine.test
import io.kotest.matchers.shouldBe
import io.loadify.core.data.repository.HistoryFilter
import io.loadify.core.model.AppError
import io.loadify.core.model.download.JobStatus
import io.loadify.core.testing.FakeClock
import io.loadify.core.testing.FakeDownloadManager
import io.loadify.core.testing.FakeHistoryRepository
import io.loadify.core.testing.FakeSavedFiles
import io.loadify.core.testing.MainDispatcherRule
import io.loadify.core.testing.Samples
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HistoryViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.of(2026, 11, 28)
    private fun at(day: LocalDate, hour: Int) = day.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    private val history = FakeHistoryRepository()
    private val files = FakeSavedFiles()
    private val manager = FakeDownloadManager()
    private val clock = FakeClock(startMillis = at(today, 18))

    private fun viewModel() = HistoryViewModel(SavedStateHandle(), history, manager, files, clock)

    @Test
    fun `rows are grouped under Today, Yesterday and dates`() = runTest {
        history.jobs.value = listOf(
            Samples.job(1, finishedAt = at(today, 9)),
            Samples.job(2, finishedAt = at(today, 8)),
            Samples.job(3, finishedAt = at(today.minusDays(1), 20)),
            Samples.job(4, finishedAt = at(today.minusDays(5), 20)),
        )
        val entries = viewModel().entries.asSnapshot()
        entries.map { (it as? HistoryEntry.Day)?.label ?: "row" }.take(5) shouldBe
            listOf("Today", "row", "row", "Yesterday", "row")
        entries.size shouldBe 7
    }

    @Test
    fun `missing files and failures read like the reference`() = runTest {
        val failed = Samples.job(2, status = JobStatus.FAILED, finalUri = null, totalBytes = 1000)
            .copy(downloadedBytes = 380, error = AppError.NoNetwork())
        history.jobs.value = listOf(Samples.job(1), failed)
        files.missing += "content://media/external/video/media/1"
        val rows = viewModel().entries.asSnapshot().filterIsInstance<HistoryEntry.Row>().map { it.item }
        rows.first { it.id == 1L }.let {
            it.missing shouldBe true
            it.meta shouldBe "File missing"
        }
        rows.first { it.id == 2L }.meta shouldBe "Download stopped at 38%"
    }

    @Test
    fun `filters narrow the list`() = runTest {
        history.jobs.value = listOf(Samples.job(1), Samples.job(2, status = JobStatus.FAILED))
        val vm = viewModel()
        vm.onFilter(HistoryFilter.FAILED)
        vm.entries.asSnapshot().filterIsInstance<HistoryEntry.Row>().map { it.item.id } shouldBe listOf(2L)
    }

    @Test
    fun `clear keeps files unless asked`() = runTest {
        history.jobs.value = listOf(Samples.job(1), Samples.job(2))
        val vm = viewModel()
        vm.effect.test {
            vm.onConfirmClear(deleteFiles = false)
            awaitItem() shouldBe HistoryEffect.Message("History cleared")
        }
        files.deleted shouldBe emptyList()
        history.jobs.value shouldBe emptyList()

        history.jobs.value = listOf(Samples.job(3))
        vm.onConfirmClear(deleteFiles = true)
        files.deleted shouldBe listOf("content://media/external/video/media/3")
    }

    @Test
    fun `opening a missing file explains instead of failing`() = runTest {
        val vm = viewModel()
        val item =
            HistoryItem(1, "t", "File missing", null, false, false, true, "content://x", "video/mp4", "https://x", 0)
        vm.effect.test {
            vm.onOpen(item)
            awaitItem() shouldBe HistoryEffect.Message("This file was moved or deleted.")
        }
    }
}
