package io.loadify.app

import io.kotest.matchers.shouldBe
import io.loadify.core.testing.FakeAppUpdates
import io.loadify.core.testing.FakeDownloadManager
import io.loadify.core.testing.FakeSettingsRepository
import io.loadify.core.testing.MainDispatcherRule
import io.loadify.core.testing.Samples
import io.loadify.core.update.UpdateState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

/** The app shell's part of the update pipeline: start-up check, prompt visibility, "Later". */
@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModelUpdateTest {
    @get:Rule val main = MainDispatcherRule()

    private val updates = FakeAppUpdates()
    private fun viewModel() = AppViewModel(FakeDownloadManager(), FakeSettingsRepository(), updates)

    @Test
    fun `start-up asks for an automatic check`() = runTest {
        viewModel()
        updates.calls shouldBe listOf("checkAutomatically")
    }

    @Test
    fun `a prompt opens the sheet and closing an offer means later`() = runTest {
        val vm = viewModel()
        val release = Samples.release()
        updates.current.value = UpdateState.Available(release)
        updates.prompt(release)
        advanceUntilIdle()
        vm.updateSheet.value shouldBe true

        vm.onUpdateSheetClosed()
        vm.updateSheet.value shouldBe false
        updates.calls shouldBe listOf("checkAutomatically", "later")
    }

    @Test
    fun `hiding a running update does not snooze it`() = runTest {
        val vm = viewModel()
        val release = Samples.release()
        updates.current.value = UpdateState.Downloading(release, 1, 2)
        updates.prompt(release)
        advanceUntilIdle()
        vm.onUpdateSheetClosed()
        vm.onHideUpdateSheet()
        vm.updateSheet.value shouldBe false
        updates.calls shouldBe listOf("checkAutomatically")
    }

    @Test
    fun `commands reach the pipeline`() = runTest {
        val vm = viewModel()
        vm.onUpdate()
        vm.onCancelUpdate()
        vm.onResumed()
        updates.calls shouldBe listOf("checkAutomatically", "update", "cancel", "onAppResumed")
        vm.releasesPageUrl shouldBe "https://github.com/o/r/releases/latest"
    }
}
