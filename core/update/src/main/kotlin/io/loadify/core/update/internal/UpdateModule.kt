package io.loadify.core.update.internal

import android.content.Context
import android.os.Build
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.loadify.core.model.common.AppBuildInfo
import io.loadify.core.update.AppUpdates
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton
import okhttp3.CookieJar
import okhttp3.OkHttpClient

/** Private directory for downloaded updates (never shared, removed once installed or stale). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class UpdateDir

/** The device's ABIs in preference order (`Build.SUPPORTED_ABIS`). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class SupportedAbis

@Module
@InstallIn(SingletonComponent::class)
internal abstract class UpdateModule {

    @Binds
    abstract fun bindAppUpdates(impl: DefaultAppUpdates): AppUpdates

    companion object {
        /**
         * Cookie-less and cache-less. Redirects are followed (asset downloads redirect to GitHub's
         * CDN) but every hop passes [ReleaseHostInterceptor], so they can't leave GitHub or HTTPS.
         * No call timeout: an ~70 MB APK on a slow link legitimately takes minutes; the read
         * timeout catches a stalled connection instead.
         */
        @Provides
        @Singleton
        @UpdateHttp
        fun client(): OkHttpClient = OkHttpClient.Builder()
            .cookieJar(CookieJar.NO_COOKIES)
            .cache(null)
            .followRedirects(true)
            .followSslRedirects(false)
            .addNetworkInterceptor(ReleaseHostInterceptor())
            .connectTimeout(CONNECT_TIMEOUT_SEC, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SEC, TimeUnit.SECONDS)
            .build()

        @Provides
        @Singleton
        fun releaseSource(@UpdateHttp client: OkHttpClient, build: AppBuildInfo): ReleaseSource =
            // Generic agent: identifies the app and version only, nothing about the person or device.
            GitHubReleaseSource(client, build.releasesRepo, userAgent = "Loadify-Android/${build.versionName}")

        @Provides
        @Singleton
        fun downloader(@UpdateHttp client: OkHttpClient): ApkDownloader = OkHttpApkDownloader(client)

        @Provides
        @Singleton
        fun inspector(@ApplicationContext context: Context): ApkInspector =
            AndroidApkInspector(context.packageManager, context.packageName)

        @Provides
        @Singleton
        fun installGateway(@ApplicationContext context: Context): InstallGateway = PackageInstallerGateway(context)

        @Provides
        @UpdateDir
        fun updateDir(@ApplicationContext context: Context): File = File(context.filesDir, "updates")

        @Provides
        @SupportedAbis
        fun supportedAbis(): List<String> = Build.SUPPORTED_ABIS.toList()

        private const val CONNECT_TIMEOUT_SEC = 15L
        private const val READ_TIMEOUT_SEC = 30L
    }
}
