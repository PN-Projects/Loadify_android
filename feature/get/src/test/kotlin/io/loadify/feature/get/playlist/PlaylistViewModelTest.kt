package io.loadify.feature.get.playlist

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import app.cash.turbine.test
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import io.loadify.core.algo.url.WebUrl
import io.loadify.core.testing.FakeProbeRepository
import io.loadify.core.testing.FakeSettingsRepository
import io.loadify.core.testing.FakeStorageLocations
import io.loadify.core.testing.MainDispatcherRule
import io.loadify.core.testing.Samples
import io.loadify.core.testing.testAppDispatchers
import io.loadify.feature.get.navigation.PlaylistRoute
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PlaylistViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val probes = FakeProbeRepository()
    private val locations = FakeStorageLocations(FakeSettingsRepository())

    private fun TestScope.viewModel(count: Int = 6, sizeEach: Long? = 100 * Samples.MB): PlaylistViewModel {
        val playlist = Samples.playlist(count = count, sizeEach = sizeEach)
        val key = probes.keyFor(requireNotNull(WebUrl.parse(playlist.sourceUrl)))
        probes.cache[key] = playlist
        val vm = PlaylistViewModel(
            SavedStateHandle(route = PlaylistRoute(key)),
            probes,
            locations,
            FakeSettingsRepository(),
            testAppDispatchers(main.dispatcher),
        )
        backgroundScope.launch { vm.state.collect {} }
        return vm
    }

    private fun TestScope.settle() {
        Snapshot.sendApplyNotifications()
        advanceUntilIdle()
    }

    @Test
    fun `everything starts ticked with a size summary`() = runTest {
        val state = viewModel().state.first { !it.loading }
        state.selection.count shouldBe 6
        state.subtitle shouldBe "6 items · ~600 MB"
    }

    @Test
    fun `typing a range selects exactly those items`() = runTest {
        val vm = viewModel()
        vm.state.first { !it.loading }
        vm.range.setTextAndPlaceCursorAtEnd("1-2, 5")
        settle()
        val sel = vm.state.value.selection
        sel.count shouldBe 3
        (5 in sel) shouldBe true
        (3 in sel) shouldBe false
    }

    @Test
    fun `invalid tokens are reported without losing the valid ones`() = runTest {
        val vm = viewModel()
        vm.state.first { !it.loading }
        vm.range.setTextAndPlaceCursorAtEnd("2, abc, 99")
        settle()
        vm.state.value.rangeError shouldBe "Not understood: abc, 99"
        vm.state.value.selection.count shouldBe 1
    }

    @Test
    fun `ticking rewrites the field in canonical form`() = runTest {
        val vm = viewModel()
        vm.state.first { !it.loading }
        vm.onSelectNone()
        listOf(4, 1, 2, 3, 6).forEach { vm.onToggle(it, true) }
        settle()
        vm.range.text.toString() shouldBe "1-4,6"
        vm.state.value.selection.count shouldBe 5
    }

    @Test
    fun `fit to free space proposes the most items that fit`() = runTest {
        // 6 × 100 MB with 450 MB free: capacity is free minus the safety margin, so 3 fit.
        locations.free = 450 * Samples.MB
        val vm = viewModel()
        vm.state.first { !it.loading }
        vm.onFitToSpace()
        val proposal = requireNotNull(vm.state.value.fit)
        proposal.summary shouldStartWith "Fits ${proposal.indices.size} of 6"
        vm.onApplyFit()
        vm.state.value.selection.count shouldBe proposal.indices.size
        vm.state.value.fit shouldBe null
    }

    /** Regression (manual test M26): flat playlists have no sizes, so nothing could be fitted. */
    @Test
    fun `entries without a size are estimated from their duration`() = runTest {
        locations.free = 900 * Samples.MB
        val vm = viewModel(sizeEach = null)
        val state = vm.state.first { !it.loading }
        // 600 s at the default 1080p preset (4500 kbps) is about 337 MB per item.
        state.rows.first().meta shouldBe "10:00 · ~337 MB"
        vm.onFitToSpace()
        // 900 MB free leaves room for two ~337 MB items after the safety margin.
        requireNotNull(vm.state.value.fit).indices.size shouldBe 2
    }

    @Test
    fun `continue hands over the compact range`() = runTest {
        val vm = viewModel()
        vm.state.first { !it.loading }
        vm.onToggle(3, false)
        vm.effect.test {
            vm.onContinue()
            (awaitItem() as PlaylistEffect.Continue).items shouldBe "1-2,4-6"
        }
    }
}
