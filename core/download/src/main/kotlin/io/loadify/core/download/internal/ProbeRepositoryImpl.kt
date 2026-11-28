package io.loadify.core.download.internal

import io.loadify.core.algo.cache.LruTtlCache
import io.loadify.core.algo.url.UrlNormalizer
import io.loadify.core.algo.url.WebUrl
import io.loadify.core.data.settings.SettingsRepository
import io.loadify.core.download.ProbeRepository
import io.loadify.core.download.ProbeStep
import io.loadify.core.engine.YtDlpEngine
import io.loadify.core.engine.resolve.LinkResolver
import io.loadify.core.engine.resolve.ResolveSettings
import io.loadify.core.engine.resolve.ResolveStep
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.common.Clock
import io.loadify.core.model.media.ProbeResult
import io.loadify.core.model.onOk
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

@Singleton
internal class ProbeRepositoryImpl @Inject constructor(
    private val engine: YtDlpEngine,
    private val resolver: LinkResolver,
    private val settings: SettingsRepository,
    clock: Clock,
) : ProbeRepository {
    private val cache = LruTtlCache<String, ProbeResult>(CAPACITY, TTL_MILLIS, clock)

    override suspend fun probe(url: WebUrl, onStep: (ProbeStep) -> Unit): Outcome<ProbeResult, AppError> {
        val key = keyFor(url)
        cache.get(key)?.let { return Outcome.Ok(it) }
        onStep(ProbeStep.PREPARING_ENGINE)
        val ready = engine.init()
        if (ready is Outcome.Err) return ready
        val config = settings.settings.first()
        val resolveSettings =
            ResolveSettings(probeTimeoutSec = config.probeTimeoutSec, extractorArgs = config.extractorArgs)
        return resolver.resolve(url, resolveSettings) { onStep(it.toProbeStep()) }.onOk { cache.put(key, it) }
    }

    override fun cached(probeKey: String): ProbeResult? = cache.get(probeKey)

    override fun keyFor(url: WebUrl): String = UrlNormalizer.canonicalKey(url)

    private fun ResolveStep.toProbeStep(): ProbeStep = when (this) {
        ResolveStep.FollowingLink -> ProbeStep.FOLLOWING_LINK
        ResolveStep.ReadingPage -> ProbeStep.READING_PAGE
        is ResolveStep.TryingAnotherMethod -> ProbeStep.TRYING_ANOTHER_METHOD
        ResolveStep.UpdatingEngine -> ProbeStep.UPDATING_ENGINE
        ResolveStep.CheckingDirectFile -> ProbeStep.CHECKING_DIRECT_FILE
        ResolveStep.SearchingPage -> ProbeStep.SEARCHING_PAGE
    }

    private companion object {
        const val CAPACITY = 16
        const val TTL_MILLIS = 10L * 60 * 1000
    }
}
