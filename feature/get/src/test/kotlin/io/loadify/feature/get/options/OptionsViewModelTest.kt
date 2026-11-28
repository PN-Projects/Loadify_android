package io.loadify.feature.get.options

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import app.cash.turbine.test
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.loadify.core.algo.url.WebUrl
import io.loadify.core.download.NetworkState
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.download.Destination
import io.loadify.core.model.download.DestinationType
import io.loadify.core.model.media.AudioFormat
import io.loadify.core.model.media.MediaKind
import io.loadify.core.model.media.ProbeResult
import io.loadify.core.model.media.QualityPreset
import io.loadify.core.model.settings.Settings
import io.loadify.core.testing.FakeDownloadManager
import io.loadify.core.testing.FakeJobRepository
import io.loadify.core.testing.FakeNetworkMonitor
import io.loadify.core.testing.FakeProbeRepository
import io.loadify.core.testing.FakeSavedFiles
import io.loadify.core.testing.FakeSettingsRepository
import io.loadify.core.testing.FakeStorageLocations
import io.loadify.core.testing.MainDispatcherRule
import io.loadify.core.testing.Samples
import io.loadify.core.testing.testAppDispatchers
import io.loadify.core.ui.components.SaveChoice
import io.loadify.feature.get.navigation.OptionsRoute
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OptionsViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val probes = FakeProbeRepository()
    private val manager = FakeDownloadManager()
    private val settings = FakeSettingsRepository()
    private val locations = FakeStorageLocations(settings)
    private val network = FakeNetworkMonitor()
    private val jobs = FakeJobRepository()
    private val files = FakeSavedFiles()

    private fun cache(result: ProbeResult): String {
        val key = probes.keyFor(requireNotNull(WebUrl.parse(result.sourceUrl)))
        probes.cache[key] = result
        return key
    }

    private fun TestScope.viewModel(key: String, items: String? = null): OptionsViewModel {
        val vm = OptionsViewModel(
            SavedStateHandle(route = OptionsRoute(key, items)),
            probes,
            manager,
            locations,
            settings,
            jobs,
            files,
            network,
            testAppDispatchers(main.dispatcher),
        )
        backgroundScope.launch { vm.state.collect {} }
        return vm
    }

    @Test
    fun `default selection follows the quality setting and labels the button`() = runTest {
        val vm = viewModel(cache(Samples.single()))
        val state = vm.state.first { !it.loading }
        state.rows.map { it.label } shouldBe listOf("2160p", "1080p", "720p")
        state.rows.map { it.size } shouldBe listOf("412 MB", "148 MB", "76 MB")
        state.selectedKey shouldBe "v:137+140"
        state.buttonLabel shouldBe "Download · 1080p · 148 MB"
        state.header?.meta shouldBe "Optics Atelier · 12:48"
    }

    @Test
    fun `switching to Audio updates the label at once`() = runTest {
        val vm = viewModel(cache(Samples.single()))
        vm.state.first { !it.loading }
        vm.onTab(MediaTab.AUDIO)
        val state = vm.state.value
        state.tab shouldBe MediaTab.AUDIO
        state.buttonLabel shouldBe "Download · M4A · 8.0 MB"
        vm.onTab(MediaTab.VIDEO)
        vm.state.value.buttonLabel shouldBe "Download · 1080p · 148 MB"
    }

    @Test
    fun `audio-first sources open on Audio`() = runTest {
        val vm = viewModel(cache(Samples.single(preferAudio = true)))
        vm.state.first { !it.loading }.tab shouldBe MediaTab.AUDIO
    }

    @Test
    fun `Download queues the selected formats and reports one job`() = runTest {
        val vm = viewModel(cache(Samples.single()))
        vm.state.first { !it.loading }
        vm.onSelect("v:136+140")
        vm.effect.test {
            vm.onDownload()
            awaitItem() shouldBe OptionsEffect.Queued(1)
        }
        val queued = manager.enqueued.single()
        queued.selection.videoFormatId shouldBe "136"
        queued.selection.audioFormatId shouldBe "140"
        queued.selection.qualityLabel shouldBe "720p"
        queued.selection.estimatedBytes shouldBe 76 * Samples.MB
        queued.destination shouldBe null
    }

    @Test
    fun `audio download converts to the chosen format`() = runTest {
        val vm = viewModel(cache(Samples.single()))
        vm.state.first { !it.loading }
        vm.onTab(MediaTab.AUDIO)
        vm.onSelect("a:MP3")
        vm.onDownload()
        val selection = manager.enqueued.single().selection
        selection.kind shouldBe MediaKind.AUDIO
        selection.audioFormat shouldBe AudioFormat.MP3
    }

    @Test
    fun `ask every time picks a folder for this download only`() = runTest {
        settings.current.value = Settings(askEveryTime = true)
        val vm = viewModel(cache(Samples.single()))
        vm.state.first { !it.loading }
        vm.effect.test {
            vm.onDownload()
            awaitItem() shouldBe OptionsEffect.PickFolder(FolderPurpose.THIS_DOWNLOAD)
            vm.onFolderPicked("content://tree/primary%3AClips", FolderPurpose.THIS_DOWNLOAD)
            awaitItem() shouldBe OptionsEffect.Queued(1)
        }
        manager.enqueued.single().destination shouldBe Destination.SafTree("content://tree/primary%3AClips")
        settings.current.value.saveLocationType shouldBe DestinationType.MEDIASTORE
    }

    @Test
    fun `a lost folder grant opens the sheet with Choose again`() = runTest {
        settings.current.value =
            Settings(saveLocationType = DestinationType.SAF_TREE, saveLocationUri = "content://tree/x")
        locations.invalid = AppError.DestInvalid()
        val vm = viewModel(cache(Samples.single()))
        vm.state.first { !it.loading }
        vm.onDownload()
        val sheet = requireNotNull(vm.state.value.sheet)
        sheet.selected shouldBe SaveChoice.FOLDER
        (sheet.folderError != null) shouldBe true
        manager.enqueued.size shouldBe 0
    }

    @Test
    fun `choosing a folder in the sheet saves it and closes the sheet`() = runTest {
        val vm = viewModel(cache(Samples.single()))
        vm.state.first { !it.loading }
        vm.onChangeLocation()
        vm.state.value.sheet?.selected shouldBe SaveChoice.DEFAULT
        vm.onFolderPicked("content://tree/new", FolderPurpose.SETTING)
        vm.state.value.sheet shouldBe null
        settings.current.value.saveLocationUri shouldBe "content://tree/new"
        vm.state.value.saveTo shouldBe "Chosen folder"
    }

    @Test
    fun `mobile data with Wi-Fi only explains the wait`() = runTest {
        network.current.value = NetworkState(connected = true, unmetered = false)
        val vm = viewModel(cache(Samples.single()))
        vm.state.first { !it.loading }.dataHint shouldBe
            "You're on mobile data. This starts on Wi-Fi (Settings → Wi-Fi only)."
    }

    @Test
    fun `playlist mode queues the chosen items with a preset`() = runTest {
        settings.current.value = Settings(defaultQuality = QualityPreset.P720)
        val vm = viewModel(cache(Samples.playlist(count = 5)), items = "2-3,5")
        val state = vm.state.first { !it.loading }
        state.header?.meta shouldBe "Optics Atelier · 3 items"
        state.buttonLabel shouldBe "Download 3 · 720p · ~300 MB"
        vm.onDownload()
        val queued = manager.enqueued.single()
        queued.count shouldBe 3
        queued.selection.presetMaxHeight shouldBe 720
    }

    @Test
    fun `a link saved before is pointed out while the file exists`() = runTest {
        val saved = Samples.job(9).copy(canonicalKey = "https://youtube.com/watch?v=Ab3kQ9")
        jobs.seed(saved)
        val vm = viewModel(cache(Samples.single()))
        val note = requireNotNull(vm.state.first { !it.loading }.alreadySaved)
        note.uri shouldBe saved.finalUri
        vm.effect.test {
            vm.onOpenSaved()
            awaitItem() shouldBe OptionsEffect.OpenFile(requireNotNull(saved.finalUri), "video/mp4")
        }
    }

    @Test
    fun `a saved file that was deleted is not a duplicate`() = runTest {
        val saved = Samples.job(9).copy(canonicalKey = "https://youtube.com/watch?v=Ab3kQ9")
        jobs.seed(saved)
        files.missing += requireNotNull(saved.finalUri)
        viewModel(cache(Samples.single())).state.first { !it.loading }.alreadySaved shouldBe null
    }

    @Test
    fun `an evicted probe is read again transparently`() = runTest {
        probes.handler = { Outcome.Ok(Samples.single()) }
        val vm = viewModel("https://youtube.com/watch?v=Ab3kQ9")
        vm.state.first { !it.loading }.header?.title shouldBe "How a lens bends light"
        probes.calls.size shouldBe 1
    }

    @Test
    fun `a failed re-read shows the error`() = runTest {
        probes.handler = { Outcome.Err(AppError.Unavailable()) }
        val vm = viewModel("https://youtube.com/watch?v=gone")
        vm.state.first { it.error != null }.error.shouldBeInstanceOf<AppError.Unavailable>()
    }
}
