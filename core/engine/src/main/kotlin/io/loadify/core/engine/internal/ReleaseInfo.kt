package io.loadify.core.engine.internal

import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The parts of a GitHub "latest release" response the updater needs, and the release's
 * `SHA2-256SUMS` file. Pure parsing; O(n) in the input size.
 */
internal data class ReleaseInfo(val tag: String, val assets: Map<String, String>) {

    companion object {
        const val BINARY_ASSET = "yt-dlp"
        const val CHECKSUM_ASSET = "SHA2-256SUMS"
        private const val SHA256_HEX_LENGTH = 64
        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        fun parse(text: String): Outcome<ReleaseInfo, AppError> {
            val root = try {
                json.parseToJsonElement(text) as? JsonObject
            } catch (e: SerializationException) {
                return Outcome.Err(AppError.Unknown(e, "release metadata unreadable"))
            } catch (e: IllegalArgumentException) {
                return Outcome.Err(AppError.Unknown(e, "release metadata unreadable"))
            }
            val tag = (root?.get("tag_name") as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
                ?: return Outcome.Err(AppError.Unknown(detail = "release has no tag"))
            val assets = (root["assets"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().mapNotNull { a ->
                val name = (a["name"] as? JsonPrimitive)?.content ?: return@mapNotNull null
                val url = (a["browser_download_url"] as? JsonPrimitive)?.content ?: return@mapNotNull null
                name to url
            }.toMap()
            return Outcome.Ok(ReleaseInfo(tag, assets))
        }

        /** `<hex>  <name>` lines → lowercase hex digest for [assetName], or null. */
        fun checksumFor(sums: String, assetName: String): String? = sums.lineSequence()
            .map { it.trim().split(Regex("\\s+"), limit = 2) }
            .firstOrNull { it.size == 2 && it[1].removePrefix("*") == assetName }
            ?.get(0)
            ?.lowercase()
            ?.takeIf { it.length == SHA256_HEX_LENGTH && it.all { c -> c in '0'..'9' || c in 'a'..'f' } }
    }
}
