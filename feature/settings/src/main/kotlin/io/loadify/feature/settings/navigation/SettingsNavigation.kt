package io.loadify.feature.settings.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import io.loadify.feature.settings.AboutRoute as AboutDestination
import io.loadify.feature.settings.SettingsRoute as SettingsDestination
import kotlinx.serialization.Serializable

@Serializable
data object SettingsRoute

@Serializable
data object AboutRoute

fun NavGraphBuilder.settingsScreens(nav: NavController, onMessage: (String) -> Unit) {
    composable<SettingsRoute> {
        SettingsDestination(onOpenAbout = { nav.navigate(AboutRoute) }, onMessage = onMessage)
    }
    composable<AboutRoute> {
        AboutDestination(onBack = { nav.popBackStack() }, onMessage = onMessage)
    }
}
