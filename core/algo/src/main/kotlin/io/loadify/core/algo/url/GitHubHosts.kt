package io.loadify.core.algo.url

/**
 * The only hosts engine and app updates may contact: GitHub, its API, and the release-asset CDN
 * that downloads redirect to. Exact names plus one fixed suffix, so `evilgithub.com` or
 * `github.com.attacker.net` never match. O(L).
 */
object GitHubHosts {
    private val EXACT = setOf("github.com", "api.github.com")
    private const val ASSET_SUFFIX = ".githubusercontent.com"

    fun isReleaseHost(host: String): Boolean {
        val h = host.lowercase().trimEnd('.')
        return h in EXACT || (h.endsWith(ASSET_SUFFIX) && h.length > ASSET_SUFFIX.length)
    }
}
