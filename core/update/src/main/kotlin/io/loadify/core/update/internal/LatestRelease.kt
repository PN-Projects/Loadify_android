package io.loadify.core.update.internal

import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull

/** The parts of GitHub's "latest release" response the updater uses. */
internal data class LatestRelease(
    val tag: String,
    val pageUrl: String,
    val notes: String,
    val assets: List<Asset>,
) {
    data class Asset(val name: String, val url: String, val size: Long, val digest: String?)

    companion object {
        private const val MAX_NOTES = 4_000
        private val json = Json { ignoreUnknownKeys = true }

        /**
         * Parses the response. Drafts and pre-releases are refused even though `releases/latest`
         * never returns them, so a future API change can't ship a test build. Assets without a
         * name, an HTTPS URL or a positive size are dropped. O(n) in the response size.
         */
        fun parse(text: String): Outcome<LatestRelease, AppError> {
            val root = try {
                json.parseToJsonElement(text) as? JsonObject
            } catch (e: SerializationException) {
                return Outcome.Err(AppError.UpdateCheckFailed(e, "release metadata unreadable"))
            } ?: return Outcome.Err(AppError.UpdateCheckFailed(detail = "release metadata is not an object"))
            val tag = root.string("tag_name")?.takeIf { it.isNotBlank() }
            val page = root.string("html_url")?.takeIf { it.startsWith("https://") }
            val problem = when {
                root.bool("draft") == true || root.bool("prerelease") == true -> "latest is a pre-release"
                tag == null -> "release has no tag"
                page == null -> "release has no page"
                else -> null
            }
            if (tag == null || page == null || problem != null) {
                return Outcome.Err(AppError.UpdateCheckFailed(detail = problem ?: "release metadata incomplete"))
            }
            val assets = (root["assets"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().mapNotNull { a ->
                val name = a.string("name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val url = a.string("browser_download_url")?.takeIf { it.startsWith("https://") }
                    ?: return@mapNotNull null
                val size = (a["size"] as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 } ?: return@mapNotNull null
                Asset(name, url, size, a.string("digest"))
            }
            val notes = root.string("body").orEmpty().take(MAX_NOTES)
            return Outcome.Ok(LatestRelease(tag, page, notes, assets))
        }

        private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)
            ?.takeIf { it.isString }?.content

        private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
    }
}
