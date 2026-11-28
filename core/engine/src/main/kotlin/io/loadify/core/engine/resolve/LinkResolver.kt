package io.loadify.core.engine.resolve

import io.loadify.core.algo.url.HostRules
import io.loadify.core.algo.url.LinkKind
import io.loadify.core.algo.url.LinkTarget
import io.loadify.core.algo.url.WebUrl
import io.loadify.core.engine.ProbeData
import io.loadify.core.engine.ProbeOptions
import io.loadify.core.engine.YtDlpEngine
import io.loadify.core.model.AppError
import io.loadify.core.model.ErrorCode
import io.loadify.core.model.Outcome
import io.loadify.core.model.media.ProbeResult
import javax.inject.Inject
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Makes "any link" work. Stops at the first success:
 *
 * 1. normalise the URL variant (and follow short links once),
 * 2. default yt-dlp probe,
 * 3. site retry profiles (≤ 3),
 * 4. one automatic engine update + retry (when the failure suggests a stale extractor),
 * 5. direct-file detection,
 * 6. yt-dlp's generic extractor,
 * 7. the most specific error seen across all attempts.
 *
 * Definitive failures (login wall, DRM, geo-block, removed, live, photos only) stop the chain
 * immediately: further attempts cannot succeed and would only produce vaguer errors. Network
 * errors are not definitive: on real devices they are often transient per-request glitches
 * (truncated reads, TLS resets) that the next attempt survives.
 * Everything is cancellable; the whole chain is bounded by [ResolveSettings.totalBudgetSec].
 */
class LinkResolver @Inject constructor(
    private val engine: YtDlpEngine,
    private val http: LinkHttp,
    private val profilesSource: RetryProfilesSource,
    private val updatePolicy: EngineUpdatePolicy,
) {
    suspend fun resolve(
        url: WebUrl,
        settings: ResolveSettings = ResolveSettings(),
        onStep: (ResolveStep) -> Unit = {},
    ): Outcome<ProbeResult, AppError> {
        val best = BestError()
        val result = withTimeoutOrNull(settings.totalBudgetSec * MILLIS_PER_SEC) {
            Chain(url, settings, best, onStep).run()
        }
        return result ?: Outcome.Err(best.orTimeout())
    }

    private inner class Chain(
        private val original: WebUrl,
        private val settings: ResolveSettings,
        private val best: BestError,
        private val onStep: (ResolveStep) -> Unit,
    ) {
        private lateinit var target: LinkTarget
        private val probeUrl: String get() = target.probeUrl.toUrlString()

        private val base: ProbeOptions
            get() = ProbeOptions(
                timeoutSec = settings.probeTimeoutSec,
                allowPlaylist = target.kind != LinkKind.SINGLE,
                extractorArgs = settings.extractorArgs,
            )

        /** Runs the plan in order; stops at the first success or a definitive failure. O(steps). */
        suspend fun run(): Outcome<ProbeResult, AppError> {
            target = normalise(original)
            for (step in plan()) {
                step()?.let { return Outcome.Ok(it) }
                if (best.stop) break
            }
            return best.result()
        }

        /** The attempt chain as data: one entry per attempt, in order. */
        private suspend fun plan(): List<suspend () -> ProbeResult?> = buildList {
            add {
                onStep(ResolveStep.ReadingPage)
                attempt(DEFAULT, base)
            }
            profilesSource.profiles().forHost(target.probeUrl.host).forEachIndexed { i, profile ->
                add {
                    onStep(ResolveStep.TryingAnotherMethod(i + 1))
                    attempt("profile:${profile.name}", base.copy(extraArgs = profile.args))
                }
            }
            add { updateEngineAndRetry() }
            add {
                onStep(ResolveStep.CheckingDirectFile)
                directFile()
            }
            add {
                onStep(ResolveStep.SearchingPage)
                attempt(GENERIC, base.copy(forceGeneric = true))
            }
        }

        /** One automatic engine update when the failures so far point at a stale extractor. */
        private suspend fun updateEngineAndRetry(): ProbeResult? {
            if (!best.suggestsStaleEngine || engine.isBusy() || !updatePolicy.mayAutoUpdate()) return null
            onStep(ResolveStep.UpdatingEngine)
            updatePolicy.recordAutoUpdateAttempt()
            return when (val updated = engine.update(updatePolicy.channel())) {
                is Outcome.Ok -> attempt(AFTER_UPDATE, base)
                is Outcome.Err -> null.also { best.offer(updated.error) }
            }
        }

        /** Rewrites the variant; short links are followed once and re-normalised. */
        private suspend fun normalise(url: WebUrl): LinkTarget {
            val first = HostRules.rewrite(url)
            if (first.kind != LinkKind.REDIRECT) return first
            onStep(ResolveStep.FollowingLink)
            return when (val followed = http.followRedirects(first.probeUrl)) {
                // yt-dlp follows many redirects itself, so a failed hop is not fatal.
                is Outcome.Err -> first.copy(kind = LinkKind.UNKNOWN)

                is Outcome.Ok -> HostRules.rewrite(followed.value).let {
                    if (it.kind == LinkKind.REDIRECT) it.copy(kind = LinkKind.UNKNOWN) else it
                }
            }
        }

        /** One engine probe; failures are recorded in [best] and reported as null. */
        private suspend fun attempt(label: String, options: ProbeOptions): ProbeResult? =
            when (val probed = engine.probe(probeUrl, options)) {
                is Outcome.Ok -> wrap(withDirectSize(probed.value), label, engineArgsOf(options))
                is Outcome.Err -> null.also { best.offer(probed.error) }
            }

        /**
         * yt-dlp's generic extractor reports no size for a plain media file, although the server
         * states it. For a single size-less format at a media-file URL, one HEAD request fills it
         * in, so Options can show the size and the space check can use it.
         */
        private suspend fun withDirectSize(data: ProbeData): ProbeData {
            if (data !is ProbeData.Single) return data
            val format = data.info.formats.singleOrNull() ?: return data
            val sizeless = format.filesize == null && format.filesizeApprox == null
            if (!sizeless || !DirectMedia.hasMediaExtension(target.probeUrl)) return data
            val length = (http.head(target.probeUrl) as? Outcome.Ok)?.value?.contentLength?.takeIf { it > 0 }
                ?: return data
            return ProbeData.Single(data.info.copy(formats = listOf(format.copy(filesize = length))))
        }

        private suspend fun directFile(): ProbeResult? {
            val url = target.probeUrl
            // HEAD failures are not offered to [best]: they say nothing about the media itself.
            val head = (http.head(url) as? Outcome.Ok)?.value
            val isMedia = head?.let { DirectMedia.isMediaResponse(it.contentType, it.finalUrl) }
                ?: DirectMedia.hasMediaExtension(url)
            if (!isMedia) return null
            val info = DirectMedia.mediaInfo(
                url = head?.finalUrl ?: url,
                contentType = head?.contentType,
                contentLength = head?.contentLength,
                contentDisposition = head?.contentDisposition,
            )
            return ProbeResult.Single(
                info = info,
                sourceUrl = original.toUrlString(),
                probeUrl = probeUrl,
                resolvedVia = DIRECT,
                engineArgs = listOf(FORCE_GENERIC),
                preferAudio = info.formats.all { it.vcodec == "none" },
            )
        }

        private fun wrap(data: ProbeData, label: String, engineArgs: List<String>): ProbeResult = when (data) {
            is ProbeData.Single -> ProbeResult.Single(
                info = data.info,
                sourceUrl = original.toUrlString(),
                probeUrl = probeUrl,
                resolvedVia = label,
                engineArgs = engineArgs,
                playlistUrl = target.playlistUrl?.toUrlString(),
                preferAudio = target.preferAudio || data.info.formats.all { it.isAudioOnly },
            )

            is ProbeData.Playlist -> ProbeResult.Playlist(
                info = data.info,
                sourceUrl = original.toUrlString(),
                probeUrl = probeUrl,
                resolvedVia = label,
                engineArgs = engineArgs,
            )
        }

        private fun engineArgsOf(options: ProbeOptions): List<String> =
            options.extraArgs + if (options.forceGeneric) listOf(FORCE_GENERIC) else emptyList()
    }

    /** Keeps the most specific error across attempts; ties keep the first. */
    private class BestError {
        private var best: AppError? = null
        private var latest: AppError? = null

        fun offer(error: AppError) {
            latest = error
            val current = best
            if (current == null || error.code.specificity > current.code.specificity) best = error
        }

        /** The latest failure is definitive: further attempts cannot help. */
        val stop: Boolean get() = latest?.let(::isDefinitive) ?: false

        val suggestsStaleEngine: Boolean
            get() = best.let { it is AppError.LoginRequired && it.isBotCheck } || best?.code in STALE_ENGINE_CODES

        fun result(): Outcome<ProbeResult, AppError> = Outcome.Err(best ?: AppError.Unknown(detail = "no attempts"))

        fun orTimeout(): AppError =
            best?.takeIf { it.code.specificity > ErrorCode.TIMEOUT_PROBE.specificity } ?: AppError.TimeoutProbe()

        private fun isDefinitive(error: AppError): Boolean = when (error) {
            is AppError.LoginRequired -> !error.isBotCheck
            else -> error.code in DEFINITIVE_CODES
        }
    }

    private companion object {
        const val MILLIS_PER_SEC = 1_000L
        const val DEFAULT = "default"
        const val AFTER_UPDATE = "after-update"
        const val GENERIC = "generic"
        const val DIRECT = "direct"
        const val FORCE_GENERIC = "--force-generic-extractor"

        val DEFINITIVE_CODES = setOf(
            ErrorCode.DRM,
            ErrorCode.GEO_BLOCKED,
            ErrorCode.UNAVAILABLE,
            ErrorCode.LIVE_UNSUPPORTED,
            ErrorCode.PHOTO_ONLY,
            ErrorCode.INVALID_INPUT,
            ErrorCode.ENGINE_INIT_FAILED,
        )

        val STALE_ENGINE_CODES = setOf(
            ErrorCode.UNSUPPORTED_URL,
            ErrorCode.EXTRACTOR_BROKEN,
            ErrorCode.FORBIDDEN,
            ErrorCode.NO_FORMATS,
            ErrorCode.FORMAT_UNAVAILABLE,
        )
    }
}
