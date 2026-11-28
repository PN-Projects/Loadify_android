package io.loadify.core.engine.resolve

import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** One named set of extra yt-dlp arguments. */
@Serializable
data class RetryProfile(val name: String, val args: List<String>)

@Serializable
internal data class RetryProfileFile(val version: Int, val profiles: Map<String, List<RetryProfile>>)

/**
 * Data-driven site retry profiles, loaded from `assets/retry_profiles.json` so they can be revised
 * without touching resolver logic.
 *
 * Host lookup walks the host's label suffixes (`music.youtube.com` → `youtube.com` → `com`):
 * O(labels) hash lookups, independent of the number of configured sites.
 */
class RetryProfiles internal constructor(private val byHost: Map<String, List<RetryProfile>>) {

    /** Site-specific profiles first, then generic (`*`) ones; at most [MAX_PER_LINK]. */
    fun forHost(host: String): List<RetryProfile> {
        val site = generateSequence(host.lowercase()) { h -> h.substringAfter('.', "").ifEmpty { null } }
            .firstNotNullOfOrNull { byHost[it] }
            .orEmpty()
        return (site + byHost[WILDCARD].orEmpty()).take(MAX_PER_LINK)
    }

    companion object {
        const val MAX_PER_LINK = 3
        private const val WILDCARD = "*"
        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        val EMPTY = RetryProfiles(emptyMap())

        /**
         * Parses the asset. A broken file is an [Outcome.Err]; the loader logs it and falls back to
         * [EMPTY] (profiles are an optimisation, not a requirement).
         */
        fun parse(text: String): Outcome<RetryProfiles, AppError> = try {
            val file = json.decodeFromString(RetryProfileFile.serializer(), text)
            val cleaned = file.profiles
                .mapKeys { it.key.lowercase() }
                .mapValues { (_, list) -> list.filter { it.args.isNotEmpty() } }
            Outcome.Ok(RetryProfiles(cleaned))
        } catch (e: SerializationException) {
            Outcome.Err(AppError.Unknown(e, "retry_profiles.json unreadable"))
        } catch (e: IllegalArgumentException) {
            Outcome.Err(AppError.Unknown(e, "retry_profiles.json invalid"))
        }
    }
}
