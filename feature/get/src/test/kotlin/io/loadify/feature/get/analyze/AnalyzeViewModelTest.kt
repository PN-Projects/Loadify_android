package io.loadify.feature.get.analyze

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import app.cash.turbine.test
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.loadify.core.download.ProbeStep
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.settings.EngineVersion
import io.loadify.core.testing.FakeEngineRepository
import io.loadify.core.testing.FakeProbeRepository
import io.loadify.core.testing.MainDispatcherRule
import io.loadify.core.testing.Samples
import io.loadify.core.testing.testAppDispatchers
import io.loadify.feature.get.navigation.AnalyzeRoute
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AnalyzeViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val probes = FakeProbeRepository()
    private val engine = FakeEngineRepository()
    private val prefetched = mutableListOf<String>()
    private val preview = object : PreviewLoader {
        override suspend fun prefetch(url: String) {
            prefetched += url
        }
    }

    private fun viewModel(url: String = "https://youtu.be/Ab3kQ9") = AnalyzeViewModel(
        SavedStateHandle(route = AnalyzeRoute(url)),
        probes,
        engine,
        preview,
        testAppDispatchers(main.dispatcher),
    )

    @Test
    fun `a single video ends on Options with the preview prefetched`() = runTest {
        probes.handler = { Outcome.Ok(Samples.single()) }
        val vm = viewModel()
        vm.effect.test {
            // The key is canonical, so youtu.be and youtube.com links share one cache entry.
            awaitItem() shouldBe AnalyzeEffect.Options("https://youtube.com/watch?v=Ab3kQ9")
        }
        vm.state.value.phase shouldBe AnalyzePhase.DONE
        prefetched shouldBe listOf("https://i.ytimg.com/vi/Ab3kQ9/hqdefault.jpg")
    }

    @Test
    fun `resolver steps narrate the headline while probing`() = runTest {
        val gate = CompletableDeferred<Unit>()
        probes.steps = listOf(ProbeStep.PREPARING_ENGINE, ProbeStep.TRYING_ANOTHER_METHOD)
        probes.handler = {
            gate.await()
            Outcome.Ok(Samples.single())
        }
        val vm = viewModel()
        vm.state.value.headline shouldBe "Trying another way…"
        vm.state.value.phase shouldBe AnalyzePhase.PROBING
        gate.complete(Unit)
    }

    @Test
    fun `a playlist opens the picker`() = runTest {
        probes.handler = { Outcome.Ok(Samples.playlist()) }
        viewModel("https://www.youtube.com/playlist?list=PL1").effect.test {
            awaitItem().shouldBeInstanceOf<AnalyzeEffect.Playlist>()
        }
    }

    @Test
    fun `a page with no usable formats is reported as such`() = runTest {
        probes.handler = { Outcome.Ok(Samples.single(info = Samples.info(formats = emptyList()))) }
        viewModel().state.value.error.shouldBeInstanceOf<AppError.NoFormats>()
    }

    @Test
    fun `retry runs the probe again`() = runTest {
        var attempts = 0
        probes.handler = {
            attempts++
            if (attempts == 1) Outcome.Err(AppError.NoNetwork()) else Outcome.Ok(Samples.single())
        }
        val vm = viewModel()
        vm.state.value.error.shouldBeInstanceOf<AppError.NoNetwork>()
        vm.state.value.errorDetails shouldBe "NO_NETWORK · https://youtu.be/Ab3kQ9"
        vm.onErrorAction()
        vm.state.value.error shouldBe null
        attempts shouldBe 2
    }

    @Test
    fun `update engine action updates then probes again`() = runTest {
        var attempts = 0
        probes.handler = {
            attempts++
            if (attempts == 1) Outcome.Err(AppError.UnsupportedUrl()) else Outcome.Ok(Samples.single())
        }
        engine.updateResult = Outcome.Ok(EngineVersion("2025.11.12", "2026.11.23", updated = true))
        val vm = viewModel()
        vm.onErrorAction()
        engine.updates shouldBe 1
        attempts shouldBe 2
        vm.state.value.phase shouldBe AnalyzePhase.DONE
    }

    @Test
    fun `failed engine update is shown instead of probing again`() = runTest {
        probes.handler = { Outcome.Err(AppError.UnsupportedUrl()) }
        val vm = viewModel()
        vm.onErrorAction()
        vm.state.value.error.shouldBeInstanceOf<AppError.EngineUpdateFailed>()
        probes.calls.size shouldBe 1
    }

    @Test
    fun `cancel closes the screen`() = runTest {
        probes.handler = { CompletableDeferred<Outcome<io.loadify.core.model.media.ProbeResult, AppError>>().await() }
        val vm = viewModel()
        vm.effect.test {
            vm.onCancel()
            awaitItem() shouldBe AnalyzeEffect.Close
        }
    }
}
