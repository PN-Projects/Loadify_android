package io.loadify.feature.get.home

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import io.kotest.matchers.shouldBe
import io.loadify.core.testing.FakeHistoryRepository
import io.loadify.core.testing.MainDispatcherRule
import io.loadify.core.testing.Samples
import io.loadify.core.testing.testAppDispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GetViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private class FakeClipboard : ClipboardSource {
        var text: String? = null
        val reads = mutableListOf<Boolean>()

        override fun readText(explicit: Boolean): String? {
            reads += explicit
            return text
        }
    }

    private val clipboard = FakeClipboard()
    private val history = FakeHistoryRepository()

    private fun viewModel() = GetViewModel(SavedStateHandle(), clipboard, history, testAppDispatchers(main.dispatcher))

    private fun TestScope.type(vm: GetViewModel, text: String) {
        vm.input.setTextAndPlaceCursorAtEnd(text)
        settle()
    }

    /** snapshotFlow needs apply notifications outside composition; then let the parse run. */
    private fun TestScope.settle() {
        Snapshot.sendApplyNotifications()
        advanceUntilIdle()
    }

    @Test
    fun `one link enables Analyze and opens Analyzing`() = runTest {
        val vm = viewModel()
        backgroundScope.launch { vm.state.collect {} }
        type(vm, "watch this https://youtu.be/Ab3kQ9!")
        vm.state.value.linkCount shouldBe 1
        vm.effect.test {
            vm.onAnalyze()
            awaitItem() shouldBe GetEffect.Analyze("https://youtu.be/Ab3kQ9")
        }
    }

    @Test
    fun `three links offer a batch`() = runTest {
        val vm = viewModel()
        backgroundScope.launch { vm.state.collect {} }
        type(vm, "https://a.example/1 https://b.example/2\nhttps://c.example/3")
        vm.state.value.linkCount shouldBe 3
        vm.effect.test {
            vm.onAnalyze()
            (awaitItem() as GetEffect.Batch).urls.size shouldBe 3
        }
    }

    @Test
    fun `pasting a non-web link shows the inline error until edited`() = runTest {
        val vm = viewModel()
        backgroundScope.launch { vm.state.collect {} }
        clipboard.text = "javascript:alert(1)"
        vm.onPaste()
        settle()
        vm.state.value.showInvalid shouldBe true
        clipboard.reads shouldBe listOf(true)
        type(vm, "javascript:alert(1) and more")
        vm.state.value.showInvalid shouldBe false
    }

    @Test
    fun `Analyze with no link flags the text instead of navigating`() = runTest {
        val vm = viewModel()
        backgroundScope.launch { vm.state.collect {} }
        type(vm, "hello")
        vm.onAnalyze()
        settle()
        vm.state.value.showInvalid shouldBe true
    }

    /** Regression (manual test M02): Go on an empty field showed "That doesn't look like a web link." */
    @Test
    fun `Analyze on an empty field does nothing`() = runTest {
        val vm = viewModel()
        backgroundScope.launch { vm.state.collect {} }
        vm.onAnalyze()
        settle()
        vm.state.value.showInvalid shouldBe false
    }

    @Test
    fun `clipboard link is suggested once and not again after use`() = runTest {
        val vm = viewModel()
        backgroundScope.launch { vm.state.collect {} }
        clipboard.text = "look https://youtu.be/Ab3kQ9"
        vm.onForeground()
        settle()
        vm.state.value.clipboardLink shouldBe "youtu.be/Ab3kQ9"
        clipboard.reads shouldBe listOf(false)

        vm.onUseClipboard()
        settle()
        vm.input.text.toString() shouldBe "https://youtu.be/Ab3kQ9"
        vm.state.value.clipboardLink shouldBe null

        type(vm, "")
        vm.onForeground()
        settle()
        vm.state.value.clipboardLink shouldBe null
    }

    @Test
    fun `recently kept shows the last completed items with their meta`() = runTest {
        history.jobs.value = listOf(Samples.job(1), Samples.job(2), Samples.job(3), Samples.job(4))
        val vm = viewModel()
        val state = vm.state.first { it.recent.isNotEmpty() }
        state.recent.map { it.id } shouldBe listOf(4L, 3L, 2L)
        state.recent.first().meta shouldBe "1080p MP4 · 148 MB"
        vm.effect.test {
            vm.onOpenRecent(state.recent.first())
            awaitItem() shouldBe GetEffect.OpenFile("content://media/external/video/media/4", "video/mp4")
        }
    }
}
