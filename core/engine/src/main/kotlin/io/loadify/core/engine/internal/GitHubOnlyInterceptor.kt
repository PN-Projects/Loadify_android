package io.loadify.core.engine.internal

import java.io.IOException
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Network allow-list for engine updates: every hop, including redirects to the
 * asset CDN, must be HTTPS on GitHub's release hosts. Anything else aborts the update.
 */
internal class GitHubOnlyInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val url = chain.request().url
        if (!url.isHttps || !isAllowed(url.host)) throw IOException("Blocked engine-update host: ${url.host}")
        return chain.proceed(chain.request())
    }

    companion object {
        private val EXACT = setOf("github.com", "api.github.com")
        private const val ASSET_SUFFIX = ".githubusercontent.com"

        fun isAllowed(host: String): Boolean = host in EXACT || host.endsWith(ASSET_SUFFIX)
    }
}
