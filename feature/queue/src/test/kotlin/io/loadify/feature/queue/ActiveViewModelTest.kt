package io.loadify.feature.queue

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import app.cash.turbine.test
import io.kotest.matchers.shouldBe
import io.loadify.core.download.ActiveJob
import io.loadify.core.download.NetworkState
import io.loadify.core.model.AppError
import io.loadify.core.model.ErrorAction
import io.loadify.core.model.download.DownloadStage
import io.loadify.core.model.download.JobStatus
import io.loadify.core.model.download.Progress
import io.loadify.core.testing.FakeDownloadManager
import io.loadify.core.testing.FakeEngineRepository
import io.loadify.core.testing.FakeNetworkMonitor
import io.loadify.core.testing.FakeSettingsRepository
import io.loadify.core.testing.FakeStorageLocations
import io.loadify.core.testing.MainDispatcherRule
import io.loadify.core.testing.Samples
import io.loadify.feature.queue.navigation.ActiveRoute
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ActiveViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val manager = FakeDownloadManager()
    private val network = FakeNetworkMonitor()
    private val settings = FakeSettingsRepository()
    private val locations = FakeStorageLocations(settings)

    private fun TestScope.viewModel(failedJob: Long? = null): ActiveViewModel {
        val vm = ActiveViewModel(
            SavedStateHandle(route = ActiveRoute(failedJob)),
            manager,
            FakeEngineRepository(),
            locations,
            network,
            settings,
        )
        backgroundScope.launch { vm.state.collect {} }
        return vm
    }

    private fun running(id: Long, percent: Float, stage: DownloadStage = DownloadStage.DOWNLOADING) = ActiveJob(
        Samples.job(id, status = JobStatus.RUNNING),
        Progress(
            downloadedBytes = (percent * 1_480_000).toLong(),
            totalBytes = 148 * Samples.MB,
            percent = percent,
            speedBytesPerSec = 8_400_000.0,
            etaSec = 11,
            stage = stage,
        ),
    )

    private fun queued(id: Long, priority: Int, group: Long? = null) =
        ActiveJob(Samples.job(id, status = JobStatus.QUEUED).copy(priority = priority, groupId = group), null)

    @Test
    fun `running card shows percent speed and eta like the reference`() = runTest {
        manager.active.value = listOf(running(1, 62f))
        val state = viewModel().state.first { !it.loading }
        state.runningCount shouldBe 1
        val card = state.cards.single()
        card.kind shouldBe CardKind.RUNNING
        card.speedLine shouldBe "8.4 MB/s"
        card.etaLine shouldBe "About 11 seconds left"
        card.meta shouldBe "1080p MP4 · 148 MB"
    }

    @Test
    fun `merging shows the purple stage line`() = runTest {
        manager.active.value = listOf(running(1, 92f, DownloadStage.MERGING))
        val card = viewModel().state.first { !it.loading }.cards.single()
        card.kind shouldBe CardKind.PROCESSING
        card.statusLine shouldBe "Merging audio and video"
    }

    @Test
    fun `interrupted on mobile data with Wi-Fi only waits for Wi-Fi`() = runTest {
        network.current.value = NetworkState(connected = true, unmetered = false)
        manager.active.value = listOf(ActiveJob(Samples.job(1, status = JobStatus.INTERRUPTED), null))
        viewModel().state.first { !it.loading }.cards.single().statusLine shouldBe "Waiting for Wi-Fi"
    }

    @Test
    fun `cancel asks first only past halfway`() = runTest {
        manager.active.value = listOf(running(1, 30f), running(2, 62f))
        val vm = viewModel()
        vm.state.first { !it.loading }
        vm.onCancel(1)
        manager.commands shouldBe listOf("cancel:1")
        vm.onCancel(2)
        vm.state.value.cancelPrompt?.percent shouldBe 62
        manager.commands shouldBe listOf("cancel:1")
        vm.onConfirmCancel()
        manager.commands shouldBe listOf("cancel:1", "cancel:2")
        vm.state.value.cancelPrompt shouldBe null
    }

    @Test
    fun `queued playlist items collapse into one waiting row`() = runTest {
        manager.active.value = listOf(queued(1, 0, group = 7), queued(2, 0, group = 7), queued(3, 0))
        val waiting = viewModel().state.first { !it.loading }.waiting
        waiting.size shouldBe 2
        waiting.first().title shouldBe "Clip 1 + 1 more"
        waiting.first().ids shouldBe listOf(1L, 2L)
    }

    @Test
    fun `reordering writes the fewest priorities and moves whole groups`() = runTest {
        manager.active.value =
            listOf(queued(1, 2048), queued(2, 1024, group = 9), queued(3, 1024, group = 9), queued(4, 0))
        val vm = viewModel()
        vm.state.first { !it.loading }
        vm.onMove(from = 2, to = 0)
        manager.commands shouldBe listOf("priority:4=${2048 + 1024}")
        manager.commands.clear()
        vm.onMove(from = 1, to = 0)
        manager.commands shouldBe listOf("priority:2=${2048 + 1024}", "priority:3=${2048 + 1024}")
    }

    @Test
    fun `a failed-notification tap opens that job's failure sheet`() = runTest {
        val failed = Samples.job(
            5,
            status = JobStatus.FAILED,
        ).copy(error = AppError.NoSpace(), errorLog = "ERROR: disk full")
        manager.active.value = listOf(ActiveJob(failed, null))
        val vm = viewModel(failedJob = 5)
        val failure = vm.state.first { it.failure != null }.failure!!
        failure.action shouldBe ErrorAction.FreeSpace
        failure.logTail shouldBe "ERROR: disk full"
        vm.effect.test {
            vm.onFailureAction()
            awaitItem() shouldBe ActiveEffect.OpenStorageSettings
        }
    }

    @Test
    fun `a lost folder is replaced and the job resumes there`() = runTest {
        val lost = Samples.job(6, status = JobStatus.PAUSED).copy(error = AppError.DestInvalid())
        manager.active.value = listOf(ActiveJob(lost, null))
        val vm = viewModel()
        vm.state.first { !it.loading }.cards.single().kind shouldBe CardKind.FOLDER_LOST
        vm.onFolderPicked(6, "content://tree/new")
        locations.adopted shouldBe listOf("content://tree/new")
        manager.commands shouldBe listOf("destination:6")
    }

    @Test
    fun `nothing active shows the empty state`() = runTest {
        viewModel().state.first { !it.loading }.isEmpty shouldBe true
    }
}
