package io.loadify.core.algo.url

/**
 * Canonical identity of a link: the key for duplicate detection (`canonical_key`),
 * the probe cache and batch de-duplication.
 *
 * Properties (property-tested): idempotent, insensitive to query-parameter order, never throws.
 */
object UrlNormalizer {

    /**
     * `canonicalKey(x) == canonicalKey(parse(canonicalKey(x)))`.
     *
     * Steps: host rules (variant rewrite + tracking removal), scheme folded to https, `www.`/`m.`/
     * `mobile.` stripped, fragment dropped, parameters stably sorted by name, trailing slash removed.
     * O(L + q log q) for q query parameters.
     */
    fun canonicalKey(url: WebUrl): String {
        val target = HostRules.rewrite(url).probeUrl
        val path = if (target.path.length > 1) target.path.trimEnd('/').ifEmpty { "/" } else target.path
        val sorted = target.query.sortedBy { it.name }
        return target.copy(
            scheme = "https",
            host = HostRules.bareHost(target.host),
            path = path,
            query = sorted,
            fragment = null,
        ).toUrlString()
    }

    /** Convenience for raw strings; returns null when [raw] is not an http(s) URL. */
    fun canonicalKey(raw: String): String? = WebUrl.parse(raw)?.let(::canonicalKey)
}
