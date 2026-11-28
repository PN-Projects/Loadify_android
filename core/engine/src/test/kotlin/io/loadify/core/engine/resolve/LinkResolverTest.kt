package io.loadify.core.engine.resolve

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.loadify.core.algo.url.WebUrl
import io.loadify.core.engine.ProbeData
import io.loadify.core.model.AppError
import io.loadify.core.model.ErrorCode
import io.loadify.core.model.Outcome
import io.loadify.core.model.errorOrNull
import io.loadify.core.model.getOrNull
import io.loadify.core.model.media.MediaInfo
import io.loadify.core.model.media.ProbeResult
import io.loadify.core.model.media.RawFormat
import io.loadify.core.model.settings.EngineChannel
import io.loadify.core.testing.FakeEngine
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Test

class LinkResolverTest {

    private val profiles: RetryProfiles = (
        RetryProfiles.parse(
            File("src/main/assets/retry_profiles.json").readText(),
        ) as Outcome.Ok
        ).value

    private class FakeHttp(
        var redirectTo: WebUrl? = null,
        var head: HeadInfo? = null,
    ) : LinkHttp {
        val followed = mutableListOf<WebUrl>()

        override suspend fun followRedirects(url: WebUrl): Outcome<WebUrl, AppError> {
            followed += url
            return redirectTo?.let { Outcome.Ok(it) } ?: Outcome.Err(AppError.NoNetwork())
        }

        override suspend fun head(url: WebUrl): Outcome<HeadInfo, AppError> =
            head?.let { Outcome.Ok(it) } ?: Outcome.Err(AppError.NoNetwork(detail = "head failed"))
    }

    private class FakePolicy(var allowed: Boolean = true) : EngineUpdatePolicy {
        var attempts = 0

        override suspend fun mayAutoUpdate() = allowed

        override suspend fun recordAutoUpdateAttempt() {
            attempts++
        }

        override suspend fun channel() = EngineChannel.STABLE
    }

    private fun media(title: String = "t", audioOnly: Boolean = false) = MediaInfo(
        id = "id", title = title, uploader = null, durationSec = 1, thumbnailUrl = null, isLive = false,
        formats = listOf(RawFormat("f", "mp4", vcodec = if (audioOnly) "none" else "avc1", acodec = "mp4a")),
        subtitles = emptyMap(), automaticCaptions = emptyMap(), extractor = "x", webpageUrl = "w",
    )

    private fun url(s: String) = requireNotNull(WebUrl.parse(s))

    private fun resolver(engine: FakeEngine, http: LinkHttp = FakeHttp(), policy: EngineUpdatePolicy = FakePolicy()) =
        LinkResolver(engine, http, { profiles }, policy)

    @Test
    fun `first attempt succeeds with normalised url and playlist hint`() = runTest {
        val engine = FakeEngine(probeHandler = { _, _ -> Outcome.Ok(ProbeData.Single(media())) })
        val result = resolver(engine).resolve(url("https://youtu.be/abcdefghijk?list=PL9&si=x")).getOrNull()
        result.shouldBeInstanceOf<ProbeResult.Single>()
        result.resolvedVia shouldBe "default"
        result.probeUrl shouldBe "https://www.youtube.com/watch?v=abcdefghijk"
        result.sourceUrl shouldBe "https://youtu.be/abcdefghijk?list=PL9&si=x"
        result.playlistUrl shouldBe "https://www.youtube.com/playlist?list=PL9"
        engine.probeCalls.single().second.allowPlaylist shouldBe false
    }

    @Test
    fun `failing attempts run profiles, update, direct file, generic in order and keep the best error`() = runTest {
        val labels = mutableListOf<String>()
        val engine = FakeEngine(probeHandler = { _, o ->
            labels += when {
                o.forceGeneric -> "generic"
                o.extraArgs.isNotEmpty() -> "profile"
                else -> "default"
            }
            Outcome.Err(if (o.forceGeneric) AppError.UnsupportedUrl() else AppError.ExtractorBroken())
        })
        val steps = mutableListOf<ResolveStep>()
        val policy = FakePolicy()
        val result = resolver(engine, policy = policy)
            .resolve(url("https://www.youtube.com/watch?v=abcdefghijk")) { steps += it }

        labels shouldContainExactly listOf("default", "profile", "profile", "profile", "default", "generic")
        engine.updateCalls.size shouldBe 1
        policy.attempts shouldBe 1
        // EXTRACTOR_BROKEN (30) outranks the generic extractor's UNSUPPORTED_URL (20).
        result.errorOrNull()?.code shouldBe ErrorCode.EXTRACTOR_BROKEN
        steps.filterIsInstance<ResolveStep.TryingAnotherMethod>().map { it.attempt } shouldBe listOf(1, 2, 3)
        (ResolveStep.UpdatingEngine in steps) shouldBe true
        (ResolveStep.CheckingDirectFile in steps) shouldBe true
        steps.last() shouldBe ResolveStep.SearchingPage
    }

    @Test
    fun `definitive login wall stops after one attempt`() = runTest {
        val engine = FakeEngine(probeHandler = { _, _ -> Outcome.Err(AppError.LoginRequired()) })
        val result = resolver(engine).resolve(url("https://www.instagram.com/p/C1a2B3c4D5e/"))
        engine.probeCalls.size shouldBe 1
        result.errorOrNull()?.code shouldBe ErrorCode.LOGIN_REQUIRED
    }

    @Test
    fun `bot check keeps trying and a later profile can win`() = runTest {
        val engine = FakeEngine(probeHandler = { _, o ->
            if (o.extraArgs.any { it.contains("mweb") }) {
                Outcome.Ok(ProbeData.Single(media()))
            } else {
                Outcome.Err(AppError.LoginRequired(isBotCheck = true))
            }
        })
        val result = resolver(engine).resolve(url("https://www.youtube.com/shorts/abcdefghijk")).getOrNull()
        result.shouldBeInstanceOf<ProbeResult.Single>()
        result.resolvedVia shouldBe "profile:youtube-mobile"
        result.engineArgs shouldBe profiles.forHost("www.youtube.com")[1].args
    }

    @Test
    fun `no automatic update while downloads run or when the policy says no`() = runTest {
        val failing = { FakeEngine(probeHandler = { _, _ -> Outcome.Err(AppError.UnsupportedUrl()) }) }
        val busy = failing().apply { busy = true }
        resolver(busy).resolve(url("https://example.com/x"))
        busy.updateCalls.size shouldBe 0
        val denied = failing()
        resolver(denied, policy = FakePolicy(allowed = false)).resolve(url("https://example.com/x"))
        denied.updateCalls.size shouldBe 0
    }

    @Test
    fun `short links are followed once and re-normalised`() = runTest {
        val http = FakeHttp(redirectTo = url("https://www.tiktok.com/@someone/video/7300000000000000000?_r=1"))
        val engine = FakeEngine(probeHandler = { _, _ -> Outcome.Ok(ProbeData.Single(media())) })
        val result = resolver(engine, http).resolve(url("https://vm.tiktok.com/ZMabc/")).getOrNull()
        http.followed.single().toUrlString() shouldBe "https://vm.tiktok.com/ZMabc/"
        result?.probeUrl shouldBe "https://www.tiktok.com/@someone/video/7300000000000000000"
        result?.sourceUrl shouldBe "https://vm.tiktok.com/ZMabc/"
    }

    @Test
    fun `direct media is detected from HEAD and downloaded via the generic extractor`() = runTest {
        val file = url("https://cdn.example.com/files/My%20Clip.mp4")
        val http = FakeHttp(head = HeadInfo(file, "video/mp4", 42_000, null))
        val engine = FakeEngine(probeHandler = { _, _ -> Outcome.Err(AppError.UnsupportedUrl()) })
        val result = resolver(engine, http, FakePolicy(allowed = false)).resolve(file).getOrNull()
        result.shouldBeInstanceOf<ProbeResult.Single>()
        result.resolvedVia shouldBe "direct"
        result.engineArgs shouldBe listOf("--force-generic-extractor")
        result.info.title shouldBe "My Clip"
        result.info.formats.single().filesize shouldBe 42_000
    }

    @Test
    fun `audio-only results prefer the audio tab`() = runTest {
        val engine = FakeEngine(probeHandler = { _, _ -> Outcome.Ok(ProbeData.Single(media(audioOnly = true))) })
        val result = resolver(engine).resolve(url("https://soundcloud.com/a/b")).getOrNull() as ProbeResult.Single
        result.preferAudio shouldBe true
    }

    @Test
    fun `total budget returns the most specific error seen or a timeout`() = runTest {
        var calls = 0
        val engine = FakeEngine(probeHandler = { _, _ ->
            calls++
            if (calls == 1) Outcome.Err(AppError.Forbidden()) else delay(60_000).let { Outcome.Err(AppError.Unknown()) }
        })
        val settings = ResolveSettings(totalBudgetSec = 30)
        resolver(engine).resolve(url("https://example.com/v"), settings).errorOrNull()?.code shouldBe
            ErrorCode.FORBIDDEN

        val slow = FakeEngine(probeHandler = { _, _ -> delay(60_000).let { Outcome.Err(AppError.Unknown()) } })
        resolver(slow).resolve(url("https://example.com/v"), settings).errorOrNull()?.code shouldBe
            ErrorCode.TIMEOUT_PROBE
    }

    @Test
    fun `a size-less direct file gets its size from one HEAD request`() = runTest {
        val engine = FakeEngine(probeHandler = { _, _ -> Outcome.Ok(ProbeData.Single(media())) })
        val http = FakeHttp(head = HeadInfo(url("https://cdn.example/clip.mp4"), "video/mp4", 32_071_424, null))
        val result = resolver(engine, http).resolve(url("https://cdn.example/clip.mp4")).getOrNull()
        (result as ProbeResult.Single).info.formats.single().filesize shouldBe 32_071_424
    }

    @Test
    fun `pages are never HEAD-requested for a size`() = runTest {
        val engine = FakeEngine(probeHandler = { _, _ -> Outcome.Ok(ProbeData.Single(media())) })
        val http = FakeHttp(head = HeadInfo(url("https://example.com/watch"), "text/html", 5_000, null))
        val result = resolver(engine, http).resolve(url("https://example.com/watch")).getOrNull()
        (result as ProbeResult.Single).info.formats.single().filesize shouldBe null
    }
}
