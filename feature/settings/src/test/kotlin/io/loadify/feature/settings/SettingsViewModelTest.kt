package io.loadify.feature.settings

import app.cash.turbine.test
import io.kotest.matchers.shouldBe
import io.loadify.core.data.logging.LogExporter
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.common.AppBuildInfo
import io.loadify.core.model.download.DestinationType
import io.loadify.core.model.media.AudioFormat
import io.loadify.core.model.media.QualityPreset
import io.loadify.core.model.settings.EngineVersion
import io.loadify.core.model.settings.Settings
import io.loadify.core.testing.FakeAppUpdates
import io.loadify.core.testing.FakeEngineRepository
import io.loadify.core.testing.FakeSettingsRepository
import io.loadify.core.testing.FakeStorageLocations
import io.loadify.core.testing.MainDispatcherRule
import io.loadify.core.testing.Samples
import io.loadify.core.ui.components.SaveChoice
import io.loadify.core.update.UpdateState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val settings = FakeSettingsRepository()
    private val locations = FakeStorageLocations(settings)
    private val engine = FakeEngineRepository()
    private val exported = mutableListOf<String>()
    private val logs = object : LogExporter {
        override suspend fun export(targetUri: String): Outcome<Unit, AppError> {
            exported += targetUri
            return Outcome.Ok(Unit)
        }
    }

    private val updates = FakeAppUpdates()
    private val build = AppBuildInfo("1.0.1", 10_001, "io.loadify", "o/r")

    private fun TestScope.viewModel(): SettingsViewModel {
        val vm = SettingsViewModel(settings, locations, engine, logs, updates, build)
        backgroundScope.launch { vm.state.collect {} }
        return vm
    }

    @Test
    fun `pickers save and close, but the format sheet stays open for its second group`() = runTest {
        val vm = viewModel()
        vm.onOpenPicker(PickerKind.QUALITY)
        advanceUntilIdle()
        vm.onPick(PickerKind.QUALITY, 0, QualityPreset.P720.name)
        advanceUntilIdle()
        settings.current.value.defaultQuality shouldBe QualityPreset.P720
        vm.state.value.picker shouldBe null

        vm.onOpenPicker(PickerKind.FORMAT)
        advanceUntilIdle()
        vm.onPick(PickerKind.FORMAT, 1, AudioFormat.OPUS.name)
        advanceUntilIdle()
        settings.current.value.defaultAudioFormat shouldBe AudioFormat.OPUS
        vm.state.value.picker?.sections?.get(1)?.selected shouldBe AudioFormat.OPUS.name
    }

    @Test
    fun `parallel downloads are clamped by validation`() = runTest {
        val vm = viewModel()
        vm.onPick(PickerKind.PARALLEL, 0, "9")
        advanceUntilIdle()
        settings.current.value.maxParallel shouldBe Settings.MAX_PARALLEL
    }

    @Test
    fun `subtitle languages are normalised`() {
        SettingsViewModel.normaliseLanguages("EN, de ;pt-BR, en, 12, x") shouldBe "en,de,pt-br"
    }

    @Test
    fun `choosing a folder saves it and gives back the old grant`() = runTest {
        settings.current.value =
            Settings(saveLocationType = DestinationType.SAF_TREE, saveLocationUri = "content://tree/old")
        val vm = viewModel()
        vm.onOpenSaveLocation()
        advanceUntilIdle()
        vm.state.value.saveSheet?.selected shouldBe SaveChoice.FOLDER
        vm.onFolderPicked("content://tree/new")
        advanceUntilIdle()
        settings.current.value.saveLocationUri shouldBe "content://tree/new"
        locations.released shouldBe listOf("content://tree/old")
        vm.state.value.saveSheet shouldBe null
    }

    @Test
    fun `ask every time toggles through the shared policy`() = runTest {
        val vm = viewModel()
        vm.onToggle(Toggle.ASK_EVERY_TIME, true)
        advanceUntilIdle()
        settings.current.value.askEveryTime shouldBe true
        vm.state.value.saveTo shouldBe "Ask every time"
        vm.onToggle(Toggle.ASK_EVERY_TIME, false)
        advanceUntilIdle()
        settings.current.value.askEveryTime shouldBe false
    }

    @Test
    fun `engine check reports the outcome`() = runTest {
        engine.updateResult = Outcome.Ok(EngineVersion("2025.11.12", "2026.11.23", updated = true))
        val vm = viewModel()
        vm.effect.test {
            vm.onCheckEngine()
            awaitItem() shouldBe SettingsEffect.Message("Engine updated to 2026.11.23")
        }
        engine.updateResult = Outcome.Err(AppError.EngineBusy())
        vm.effect.test {
            vm.onCheckEngine()
            awaitItem() shouldBe SettingsEffect.Message(AppError.EngineBusy().message)
        }
    }

    @Test
    fun `logs export only to the picked file`() = runTest {
        val vm = viewModel()
        vm.onExportLogs(null)
        advanceUntilIdle()
        vm.onExportLogs("content://docs/loadify-log.txt")
        advanceUntilIdle()
        exported shouldBe listOf("content://docs/loadify-log.txt")
    }

    // --- App updates ---

    @Test
    fun `check for updates asks GitHub, then says when nothing is new`() = runTest {
        val vm = viewModel()
        vm.effect.test {
            vm.onCheckUpdates()
            updates.calls shouldBe listOf("checkNow")
            updates.current.value = UpdateState.Checking
            advanceUntilIdle()
            updates.current.value = UpdateState.UpToDate("1.0.1")
            awaitItem() shouldBe SettingsEffect.Message("Loadify is up to date (version 1.0.1)")
            // Later automatic results don't produce messages the person didn't ask for.
            updates.current.value = UpdateState.Failed(AppError.UpdateCheckFailed(), null)
            advanceUntilIdle()
            expectNoEvents()
        }
    }

    @Test
    fun `failed manual check explains offline plainly`() = runTest {
        val vm = viewModel()
        vm.effect.test {
            vm.onCheckUpdates()
            updates.current.value = UpdateState.Failed(AppError.NoNetwork(), null)
            awaitItem() shouldBe SettingsEffect.Message("No connection. Check again when you're online.")
        }
    }

    @Test
    fun `a found release reopens its prompt instead of checking again`() = runTest {
        updates.current.value = UpdateState.Available(Samples.release())
        val vm = viewModel()
        vm.onCheckUpdates()
        updates.calls shouldBe listOf("reopenPrompt")
        advanceUntilIdle()
        vm.state.value.appUpdate shouldBe AppUpdateRow("Update", "Version 1.2.0 is available")
    }

    @Test
    fun `update row follows the pipeline`() {
        val r = Samples.release()
        fun row(s: UpdateState) = SettingsViewModel.appUpdateRow(s, "1.0.1")
        row(UpdateState.Idle) shouldBe AppUpdateRow("Check", "You have version 1.0.1")
        row(UpdateState.Checking).value shouldBe "Checking…"
        row(UpdateState.UpToDate("1.0.1")).subtitle shouldBe "Up to date · version 1.0.1"
        row(UpdateState.NeedsInstallPermission(r)).subtitle shouldBe "Version 1.2.0 · allow installs to continue"
        row(UpdateState.Downloading(r, 32 * Samples.MB, 64 * Samples.MB)).value shouldBe "50%"
        row(UpdateState.Verifying(r)).value shouldBe "Checking…"
        row(UpdateState.ReadyToInstall(r)).value shouldBe "Install"
        row(UpdateState.Installing(r)).value shouldBe "Installing…"
        row(UpdateState.Failed(AppError.UpdateVerifyFailed(), r)) shouldBe
            AppUpdateRow("Retry", "Update couldn't be verified")
        row(UpdateState.Failed(AppError.UpdateKeyMismatch(), r)).value shouldBe "Details"
    }

    @Test
    fun `automatic update checks can be turned off`() = runTest {
        val vm = viewModel()
        vm.onToggle(Toggle.APP_UPDATE_AUTO_CHECK, false)
        advanceUntilIdle()
        settings.current.value.appUpdateAutoCheck shouldBe false
    }
}
