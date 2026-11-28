package io.loadify.feature.history.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import io.loadify.feature.history.HistoryRoute as HistoryDestination
import kotlinx.serialization.Serializable

@Serializable
data object HistoryRoute

/** History tab. "Download again" hands the link to the Get flow through [onAnalyze]. */
fun NavGraphBuilder.historyScreen(onAnalyze: (String) -> Unit, onMessage: (String) -> Unit) {
    composable<HistoryRoute> { HistoryDestination(onAnalyze = onAnalyze, onMessage = onMessage) }
}
