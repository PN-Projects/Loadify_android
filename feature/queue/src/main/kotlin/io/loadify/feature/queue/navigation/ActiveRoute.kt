package io.loadify.feature.queue.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import io.loadify.feature.queue.ActiveRoute as ActiveDestination
import kotlinx.serialization.Serializable

/**
 * Active tab. [failedJob] opens that job's Failure sheet (tap on a "Failed" notification).
 */
@Serializable
data class ActiveRoute(val failedJob: Long? = null)

fun NavGraphBuilder.activeScreen(onGoToGet: () -> Unit, onOpenSettings: () -> Unit, onMessage: (String) -> Unit) {
    composable<ActiveRoute> {
        ActiveDestination(onGoToGet = onGoToGet, onOpenSettings = onOpenSettings, onMessage = onMessage)
    }
}
