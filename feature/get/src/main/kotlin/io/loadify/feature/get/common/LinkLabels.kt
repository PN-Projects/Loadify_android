package io.loadify.feature.get.common

import io.loadify.core.algo.url.HostRules
import io.loadify.core.algo.url.WebUrl

/**
 * Short, readable link text for the clipboard line, the Analyzing link card and the Options header:
 * "youtu.be/Ab3kQ9", "youtube.com/watch?v=Ab3kQ9". Only the identifying `v` parameter is kept,
 * so tracking or token parameters never show up on screen. O(L).
 */
internal object LinkLabels {
    private const val MAX = 40
    private const val ELLIPSIS = "…"

    fun short(url: WebUrl): String {
        val path = url.path.trimEnd('/')
        val id = url.param("v")?.let { "?v=$it" }.orEmpty()
        val text = HostRules.bareHost(url.host) + path + id
        return if (text.length <= MAX) text else text.take(MAX - 1) + ELLIPSIS
    }

    fun short(raw: String): String = WebUrl.parse(raw)?.let(::short) ?: raw.take(MAX)

    fun host(raw: String): String = WebUrl.parse(raw)?.host?.let(HostRules::bareHost) ?: raw.take(MAX)
}
