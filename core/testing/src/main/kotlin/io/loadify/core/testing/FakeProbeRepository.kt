package io.loadify.core.testing

import io.loadify.core.algo.url.UrlNormalizer
import io.loadify.core.algo.url.WebUrl
import io.loadify.core.download.ProbeRepository
import io.loadify.core.download.ProbeStep
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.media.ProbeResult
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * [ProbeRepository] driven by [handler]; successful results are cached under the canonical key
 * like the real repository. [steps] are reported before the handler runs.
 */
class FakeProbeRepository : ProbeRepository {
    var steps: List<ProbeStep> = listOf(ProbeStep.PREPARING_ENGINE, ProbeStep.READING_PAGE)
    var handler: suspend (WebUrl) -> Outcome<ProbeResult, AppError> = { Outcome.Err(AppError.UnsupportedUrl()) }
    val cache = ConcurrentHashMap<String, ProbeResult>()
    val calls = CopyOnWriteArrayList<WebUrl>()

    override suspend fun probe(url: WebUrl, onStep: (ProbeStep) -> Unit): Outcome<ProbeResult, AppError> {
        calls += url
        cache[keyFor(url)]?.let { return Outcome.Ok(it) }
        steps.forEach(onStep)
        val result = handler(url)
        if (result is Outcome.Ok) cache[keyFor(url)] = result.value
        return result
    }

    override fun cached(probeKey: String): ProbeResult? = cache[probeKey]

    override fun keyFor(url: WebUrl): String = UrlNormalizer.canonicalKey(url)
}
