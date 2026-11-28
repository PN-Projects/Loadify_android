package io.loadify.feature.get.batch

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import app.cash.turbine.test
import io.kotest.matchers.shouldBe
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.media.MediaKind
import io.loadify.core.model.media.QualityPreset
import io.loadify.core.testing.FakeDownloadManager
import io.loadify.core.testing.FakeProbeRepository
import io.loadify.core.testing.FakeSettingsRepository
import io.loadify.core.testing.MainDispatcherRule
import io.loadify.core.testing.Samples
import io.loadify.feature.get.navigation.BatchRoute
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BatchViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val probes = FakeProbeRepository()
    private val manager = FakeDownloadManager()
    private val urls = listOf("https://youtu.be/a1", "https://vimeo.com/2", "https://www.youtube.com/playlist?list=PL1")

    private fun viewModel() =
        BatchViewModel(SavedStateHandle(route = BatchRoute(urls)), probes, manager, FakeSettingsRepository())

    @Test
    fun `all links queued goes straight to Active`() = runTest {
        probes.handler = { url ->
            if (url.path.contains(
                    "playlist",
                )
            ) {
                Outcome.Ok(Samples.playlist(count = 4))
            } else {
                Outcome.Ok(Samples.single(url.toUrlString()))
            }
        }
        val vm = viewModel()
        vm.onPreset(QualityPreset.P720)
        vm.effect.test {
            vm.onQueueAll()
            awaitItem() shouldBe BatchEffect.Queued(6)
        }
        manager.enqueued.map { it.selection.presetMaxHeight }.distinct() shouldBe listOf(720)
        vm.state.value.rows.map { it.status }.distinct() shouldBe listOf(LinkStatus.QUEUED)
    }

    @Test
    fun `a failing link stays visible and the rest are queued`() = runTest {
        probes.handler = { url ->
            if (url.host ==
                "vimeo.com"
            ) {
                Outcome.Err(AppError.LoginRequired())
            } else {
                Outcome.Ok(Samples.single(url.toUrlString()))
            }
        }
        val vm = viewModel()
        vm.onQueueAll()
        val state = vm.state.value
        state.finished shouldBe true
        state.queued shouldBe 2
        state.rows.first { it.url.contains("vimeo") }.let {
            it.status shouldBe LinkStatus.FAILED
            it.detail shouldBe "Needs a login"
        }
    }

    @Test
    fun `audio only preset queues audio`() = runTest {
        probes.handler = { url -> Outcome.Ok(Samples.single(url.toUrlString())) }
        val vm = viewModel()
        vm.onRemove(urls.last())
        vm.onPreset(QualityPreset.AUDIO_ONLY)
        vm.onQueueAll()
        manager.enqueued.map { it.selection.kind }.distinct() shouldBe listOf(MediaKind.AUDIO)
        manager.enqueued.size shouldBe 2
    }
}
