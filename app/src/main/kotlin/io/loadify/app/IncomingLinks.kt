package io.loadify.app

import io.loadify.core.algo.url.UrlExtractor
import io.loadify.core.algo.url.WebUrl

/** What an incoming intent asks for, after validation. */
sealed interface Incoming {
    data class Analyze(val url: String) : Incoming

    data class Batch(val urls: List<String>) : Incoming

    data class FailedJob(val id: Long) : Incoming

    /** Something was shared but it held no web link. */
    data object NoLink : Incoming
}

/**
 * Validates share-sheet and view intents. Only http(s) links are accepted; shared
 * text is scanned with the same extractor as the paste field, so "Look at this: https://…" works.
 * Everything else is ignored. Pure, so the rules are unit-tested without Android.
 */
object IncomingLinks {
    const val ACTION_SEND = "android.intent.action.SEND"
    const val ACTION_VIEW = "android.intent.action.VIEW"

    /** Shared text is scanned, but never more than this (a share can be a whole document). */
    private const val MAX_TEXT = 64 * 1024

    fun route(action: String?, type: String?, text: CharSequence?, data: String?, failedJob: Long?): Incoming? = when {
        failedJob != null && failedJob > 0 -> Incoming.FailedJob(failedJob)
        action == ACTION_SEND && type?.startsWith("text/") == true -> fromText(text?.take(MAX_TEXT)?.toString())
        action == ACTION_VIEW && data != null -> WebUrl.parse(data)?.let { Incoming.Analyze(it.toUrlString()) }
        else -> null
    }

    private fun fromText(text: String?): Incoming {
        val links = UrlExtractor.extract(text.orEmpty())
        return when (links.size) {
            0 -> Incoming.NoLink
            1 -> Incoming.Analyze(links.single().toUrlString())
            else -> Incoming.Batch(links.map(WebUrl::toUrlString))
        }
    }
}
