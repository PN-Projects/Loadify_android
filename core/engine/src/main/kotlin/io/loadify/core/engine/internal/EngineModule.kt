package io.loadify.core.engine.internal

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.loadify.core.engine.YtDlpEngine
import io.loadify.core.engine.resolve.LinkHttp
import io.loadify.core.engine.resolve.OkHttpLinkHttp
import io.loadify.core.engine.resolve.RetryProfilesSource
import io.loadify.core.engine.resolve.SafeDns
import io.loadify.core.model.common.AppDispatchers
import io.loadify.core.model.common.AppLogger
import java.util.concurrent.TimeUnit
import javax.inject.Singleton
import okhttp3.CookieJar
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
internal abstract class EngineModule {

    @Binds
    abstract fun bindEngine(impl: YoutubeDlAndroidEngine): YtDlpEngine

    companion object {
        /**
         * Cookie-less, no cache, no automatic redirects (each hop is checked), and
         * DNS that refuses private/loopback targets (SSRF guard).
         */
        @Provides
        @Singleton
        @ResolverHttp
        fun resolverClient(): OkHttpClient = OkHttpClient.Builder()
            .cookieJar(CookieJar.NO_COOKIES)
            .cache(null)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .dns(SafeDns())
            .connectTimeout(RESOLVER_TIMEOUT_SEC, TimeUnit.SECONDS)
            .readTimeout(RESOLVER_TIMEOUT_SEC, TimeUnit.SECONDS)
            .build()

        /** HTTPS-only redirects within GitHub release hosts; long enough for the ~3 MB engine. */
        @Provides
        @Singleton
        @EngineUpdateHttp
        fun updateClient(@ResolverHttp base: OkHttpClient): OkHttpClient = base.newBuilder()
            .followRedirects(true)
            .followSslRedirects(false)
            .addNetworkInterceptor(GitHubOnlyInterceptor())
            .readTimeout(UPDATE_READ_TIMEOUT_SEC, TimeUnit.SECONDS)
            .callTimeout(UPDATE_CALL_TIMEOUT_MIN, TimeUnit.MINUTES)
            .build()

        @Provides
        @Singleton
        fun linkHttp(@ResolverHttp client: OkHttpClient): LinkHttp = OkHttpLinkHttp(client)

        @Provides
        @Singleton
        fun retryProfiles(
            @ApplicationContext context: Context,
            dispatchers: AppDispatchers,
            logger: AppLogger,
        ): RetryProfilesSource = AssetRetryProfilesSource(context, dispatchers, logger)

        private const val RESOLVER_TIMEOUT_SEC = 6L
        private const val UPDATE_READ_TIMEOUT_SEC = 30L
        private const val UPDATE_CALL_TIMEOUT_MIN = 5L
    }
}
