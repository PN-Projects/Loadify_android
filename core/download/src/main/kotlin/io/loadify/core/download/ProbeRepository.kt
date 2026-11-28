package io.loadify.core.download

import io.loadify.core.algo.url.WebUrl
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.media.ProbeResult

/** What Analyzing narrates. */
enum class ProbeStep {
    PREPARING_ENGINE,
    FOLLOWING_LINK,
    READING_PAGE,
    TRYING_ANOTHER_METHOD,
    UPDATING_ENGINE,
    CHECKING_DIRECT_FILE,
    SEARCHING_PAGE,
}

/**
 * Link → [ProbeResult] with a 10-minute in-memory cache keyed by canonical URL: a second
 * Analyze of the same link within 10 minutes is instant. Cancellation of the caller kills the
 * engine process.
 */
interface ProbeRepository {
    suspend fun probe(url: WebUrl, onStep: (ProbeStep) -> Unit = {}): Outcome<ProbeResult, AppError>

    /** The cached result for a probe key (Options / Playlist screens read it), or null if evicted. */
    fun cached(probeKey: String): ProbeResult?

    /** Canonical key used as the navigation argument between Analyze and Options. */
    fun keyFor(url: WebUrl): String
}
