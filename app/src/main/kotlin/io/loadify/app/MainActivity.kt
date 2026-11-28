package io.loadify.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import dagger.hilt.android.AndroidEntryPoint
import io.loadify.core.download.DownloadIntents
import io.loadify.core.ui.theme.LoadifyTheme

/**
 * Single activity. Hosts the Compose navigation graph. `singleTask`, so links shared
 * while the app is open arrive in [onNewIntent] and reuse this instance.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val app: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        // Dark-only app: transparent bars with light icons, content draws edge to edge.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        // Only a fresh launch carries a new intent; after rotation it was already handled.
        if (savedInstanceState == null) route(intent)
        setContent {
            LoadifyTheme {
                LoadifyApp()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        route(intent)
    }

    private fun route(intent: Intent) {
        val failed = intent.getLongExtra(DownloadIntents.EXTRA_FAILED_JOB, -1L).takeIf { it > 0 }
        val text = if (intent.action == Intent.ACTION_SEND) {
            intent.getCharSequenceExtra(Intent.EXTRA_TEXT)
        } else {
            null
        }
        app.onIncoming(IncomingLinks.route(intent.action, intent.type, text, intent.dataString, failed))
    }
}
