package io.loadify.feature.get.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import io.loadify.feature.get.analyze.AnalyzeRoute as AnalyzeDestination
import io.loadify.feature.get.batch.BatchRoute as BatchDestination
import io.loadify.feature.get.home.GetRoute as GetDestination
import io.loadify.feature.get.options.OptionsRoute as OptionsDestination
import io.loadify.feature.get.playlist.PlaylistRoute as PlaylistDestination

/** Analyze a link from anywhere (share sheet, Get). Re-sharing while analyzing replaces it. */
fun NavController.navigateToAnalyze(url: String) {
    navigate(AnalyzeRoute(url)) {
        popUpTo<GetRoute>()
    }
}

/**
 * The Get flow: Get → Analyzing → Options (or Playlist picker → Options), and Batch review.
 * Analyzing removes itself once it hands over, so Back from Options returns to Get.
 */
fun NavGraphBuilder.getFlow(nav: NavController, callbacks: GetFlowCallbacks) {
    composable<GetRoute> {
        GetDestination(
            onAnalyze = nav::navigateToAnalyze,
            onBatch = { nav.navigate(BatchRoute(it)) },
            onMessage = callbacks.onMessage,
        )
    }
    composable<AnalyzeRoute> {
        AnalyzeDestination(
            onOptions = { key -> nav.navigate(OptionsRoute(key)) { popUpTo<AnalyzeRoute> { inclusive = true } } },
            onPlaylist = { key -> nav.navigate(PlaylistRoute(key)) { popUpTo<AnalyzeRoute> { inclusive = true } } },
            onOpenSettings = callbacks.onOpenSettings,
            onClose = { nav.popBackStack() },
            onMessage = callbacks.onMessage,
        )
    }
    composable<PlaylistRoute> {
        PlaylistDestination(
            onBack = { nav.popBackStack() },
            onContinue = { key, items -> nav.navigate(OptionsRoute(key, items)) },
            onMessage = callbacks.onMessage,
        )
    }
    composable<OptionsRoute> {
        OptionsDestination(
            onBack = { nav.popBackStack() },
            onQueued = callbacks.onQueued,
            onMessage = callbacks.onMessage,
        )
    }
    composable<BatchRoute> {
        BatchDestination(onBack = { nav.popBackStack() }, onQueued = callbacks.onQueued)
    }
}
