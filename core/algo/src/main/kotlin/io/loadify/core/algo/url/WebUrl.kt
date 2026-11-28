package io.loadify.core.algo.url

/**
 * A parsed `http`/`https` URL. Immutable; components keep their original
 * percent-encoding so round-tripping never changes meaning.
 *
 * User-info (`user:pass@`) is dropped during parsing: credentials are never forwarded and the
 * `https://trusted@evil.example` confusion trick cannot survive normalisation.
 *
 * @property scheme `http` or `https`, lowercase.
 * @property host lowercase host without a trailing dot; IPv6 literals keep their brackets.
 * @property port explicit non-default port, or null.
 * @property path always starts with `/`.
 */
data class WebUrl(
    val scheme: String,
    val host: String,
    val port: Int?,
    val path: String,
    val query: List<QueryParam>,
    val fragment: String?,
) {
    /** Non-empty path segments. O(|path|). */
    val pathSegments: List<String> get() = path.split('/').filter { it.isNotEmpty() }

    /** First value of query parameter [name], or null. O(q). */
    fun param(name: String): String? = query.firstOrNull { it.name == name }?.value

    /** Serialises back to a URL string. O(L). */
    fun toUrlString(): String = buildString {
        append(scheme).append(SCHEME_SEPARATOR).append(host)
        if (port != null) append(':').append(port)
        append(path)
        if (query.isNotEmpty()) {
            append('?')
            query.forEachIndexed { i, p ->
                if (i > 0) append('&')
                append(p.name)
                if (p.value != null) append('=').append(p.value)
            }
        }
        if (fragment != null) append('#').append(fragment)
    }

    override fun toString(): String = toUrlString()

    companion object {
        /** Anything longer is rejected as invalid input. */
        const val MAX_LENGTH = 2048
        private const val SCHEME_SEPARATOR = "://"
        private const val MAX_HOST_LENGTH = 253
        private const val MAX_PORT = 65_535
        private const val MAX_PORT_DIGITS = 5
        private const val HTTPS_PORT = 443
        private const val HTTP_PORT = 80
        private val AUTHORITY_END = charArrayOf('/', '?', '#')

        /**
         * Parses [raw] or returns null when it is not a well-formed http(s) URL. Never throws.
         * Each step scans its slice once: O(L) time, O(L) space.
         */
        fun parse(raw: String): WebUrl? {
            val text = raw.trim()
            val scheme = schemeOf(text) ?: return null
            val authorityStart = scheme.length + SCHEME_SEPARATOR.length
            val authorityEnd = text.indexOfAny(AUTHORITY_END, authorityStart).takeIf { it >= 0 } ?: text.length
            val authority = text.substring(authorityStart, authorityEnd).substringAfterLast('@')
            val hostPort = parseHostPort(authority, scheme) ?: return null
            val tail = splitTail(text.substring(authorityEnd)) ?: return null
            return WebUrl(scheme, hostPort.host, hostPort.port, tail.path, tail.query, tail.fragment)
        }

        private fun schemeOf(text: String): String? {
            if (text.isEmpty() || text.length > MAX_LENGTH) return null
            val end = text.indexOf(SCHEME_SEPARATOR)
            val scheme = if (end > 0) text.substring(0, end).lowercase() else return null
            return scheme.takeIf { it == "http" || it == "https" }
        }

        private class HostPort(val host: String, val port: Int?)

        private class Tail(val path: String, val query: List<QueryParam>, val fragment: String?)

        /** Splits `/path?query#fragment`; whitespace in path or query makes the URL invalid. */
        private fun splitTail(rest: String): Tail? {
            val hashAt = rest.indexOf('#')
            val beforeFragment = if (hashAt >= 0) rest.substring(0, hashAt) else rest
            val fragment = if (hashAt >= 0) rest.substring(hashAt + 1).ifEmpty { null } else null
            val qAt = beforeFragment.indexOf('?')
            val path = if (qAt >= 0) beforeFragment.substring(0, qAt) else beforeFragment
            val query = if (qAt >= 0) beforeFragment.substring(qAt + 1) else ""
            if (beforeFragment.any { it.isWhitespace() }) return null
            return Tail(path.ifEmpty { "/" }, parseQuery(query), fragment)
        }

        private fun parseHostPort(authority: String, scheme: String): HostPort? {
            val split = splitHostAndPort(authority) ?: return null
            val host = split.first.lowercase().trimEnd('.')
            val port = parsePort(split.second)
            val valid = isValidHost(host) && port != INVALID_PORT
            val defaultPort = if (scheme == "https") HTTPS_PORT else HTTP_PORT
            return if (valid) HostPort(host, port?.takeIf { it != defaultPort }) else null
        }

        /** `[v6]:port` or `host:port`; returns host text and raw port text (null when absent). */
        private fun splitHostAndPort(authority: String): Pair<String, String?>? = when {
            authority.isEmpty() -> null

            authority.startsWith("[") -> splitIpv6HostAndPort(authority)

            else -> {
                val colon = authority.lastIndexOf(':')
                if (colon < 0) authority to null else authority.substring(0, colon) to authority.substring(colon + 1)
            }
        }

        private fun splitIpv6HostAndPort(authority: String): Pair<String, String?>? {
            val close = authority.indexOf(']')
            val tail = if (close >= 0) authority.substring(close + 1) else return null
            if (tail.isNotEmpty() && !tail.startsWith(":")) return null
            return authority.substring(0, close + 1) to tail.removePrefix(":").ifEmpty { null }
        }

        private const val INVALID_PORT = -1

        /** Null when absent; [INVALID_PORT] when present but malformed or out of range. */
        private fun parsePort(text: String?): Int? = when {
            text == null -> null
            text.isEmpty() || text.length > MAX_PORT_DIGITS || !text.all { it.isDigit() } -> INVALID_PORT
            else -> text.toInt().takeIf { it in 1..MAX_PORT } ?: INVALID_PORT
        }

        private fun isValidHost(host: String): Boolean = when {
            host.isEmpty() || host.length > MAX_HOST_LENGTH -> false

            host.startsWith("[") -> isValidIpv6Literal(host)

            host.startsWith('.') || host.contains("..") -> false

            // Letters include Unicode for IDN hosts; yt-dlp and OkHttp handle punycode themselves.
            else -> host.all { it.isLetterOrDigit() || it == '-' || it == '.' || it == '_' }
        }

        private fun isValidIpv6Literal(host: String): Boolean {
            if (!host.endsWith("]") || host.length <= 2) return false
            return host.substring(1, host.length - 1).all { it.isDigit() || it in 'a'..'f' || it == ':' || it == '.' }
        }

        private fun parseQuery(raw: String): List<QueryParam> {
            if (raw.isEmpty()) return emptyList()
            return raw.split('&').filter { it.isNotEmpty() }.map { piece ->
                val eq = piece.indexOf('=')
                if (eq < 0) QueryParam(piece, null) else QueryParam(piece.substring(0, eq), piece.substring(eq + 1))
            }
        }
    }
}
