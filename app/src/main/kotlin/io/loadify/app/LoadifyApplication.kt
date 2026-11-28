package io.loadify.app

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import io.loadify.core.download.DownloadStartup
import javax.inject.Inject

/**
 * Hilt root. Kept deliberately light: reconciliation, the janitor and the engine check run
 * asynchronously off the main thread so cold start stays under 1 s.
 */
@HiltAndroidApp
class LoadifyApplication : Application() {
    @Inject lateinit var startup: DownloadStartup

    override fun onCreate() {
        super.onCreate()
        startup.onAppStart()
    }
}
