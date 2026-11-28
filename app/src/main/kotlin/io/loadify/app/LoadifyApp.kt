package io.loadify.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.loadify.core.ui.components.BottomTabBar
import io.loadify.core.ui.components.GhostButton
import io.loadify.core.ui.components.LoadifyBottomSheet
import io.loadify.core.ui.components.LoadifySnackbarHost
import io.loadify.core.ui.components.PrimaryButton
import io.loadify.core.ui.components.TabItem
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.platform.ObserveEffects
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyTheme
import io.loadify.feature.get.navigation.BatchRoute
import io.loadify.feature.get.navigation.GetFlowCallbacks
import io.loadify.feature.get.navigation.GetRoute
import io.loadify.feature.get.navigation.getFlow
import io.loadify.feature.get.navigation.navigateToAnalyze
import io.loadify.feature.history.navigation.HistoryRoute
import io.loadify.feature.history.navigation.historyScreen
import io.loadify.feature.queue.navigation.ActiveRoute
import io.loadify.feature.queue.navigation.activeScreen
import io.loadify.feature.settings.navigation.SettingsRoute
import io.loadify.feature.settings.navigation.settingsScreens
import kotlin.reflect.KClass
import kotlinx.coroutines.launch

/** The four tabs and the route class that marks each one's root screen. */
private enum class Tab(val label: String, val icon: LoadifyIcon, val root: KClass<*>) {
    GET("Get", LoadifyIcon.Link, GetRoute::class),
    ACTIVE("Active", LoadifyIcon.ArrowDownToLine, ActiveRoute::class),
    HISTORY("History", LoadifyIcon.History, HistoryRoute::class),
    SETTINGS("Settings", LoadifyIcon.Sliders, SettingsRoute::class),
}

/**
 * App root: navigation host, bottom tab bar (only on tab roots; hidden on Analyze, Options and
 * the other flow screens), app-wide snackbars, intent routing and the notification rationale.
 */
@Composable
fun LoadifyApp(viewModel: AppViewModel = hiltViewModel()) {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val showMessage: (String) -> Unit = remember(scope, snackbar) {
        { text -> scope.launch { snackbar.showSnackbar(text) } }
    }
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val prompt by viewModel.notificationPrompt.collectAsStateWithLifecycle()
    val entry by nav.currentBackStackEntryAsState()
    val tab = Tab.entries.firstOrNull { entry?.destination?.hasRoute(it.root) == true }

    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    ObserveEffects(viewModel.links) { incoming ->
        when (incoming) {
            is Incoming.Analyze -> nav.navigateToAnalyze(incoming.url)
            is Incoming.Batch -> nav.navigate(BatchRoute(incoming.urls)) { popUpTo<GetRoute>() }
            is Incoming.FailedJob -> nav.navigateToTab(ActiveRoute(failedJob = incoming.id))
            Incoming.NoLink -> showMessage("No web link in what was shared.")
        }
    }

    Column(Modifier.fillMaxSize().background(LoadifyColors.Ink)) {
        Box(
            Modifier
                .weight(1f)
                .statusBarsPadding()
                .then(if (tab == null) Modifier.navigationBarsPadding() else Modifier)
                .imePadding(),
        ) {
            NavHost(nav, startDestination = GetRoute) {
                getFlow(
                    nav,
                    GetFlowCallbacks(
                        onQueued = { count ->
                            // Unwind the Get flow first; otherwise Active would be saved as part of
                            // the Get tab's stack and come back when Get is tapped.
                            nav.popBackStack<GetRoute>(inclusive = false)
                            nav.navigateToTab(ActiveRoute())
                            showMessage(if (count > 1) "Added $count to queue" else "Added to queue")
                            viewModel.onQueued(needsNotificationPermission(context))
                        },
                        onOpenSettings = { nav.navigateToTab(SettingsRoute) },
                        onMessage = showMessage,
                    ),
                )
                activeScreen(
                    onGoToGet = { nav.navigateToTab(GetRoute) },
                    onOpenSettings = { nav.navigateToTab(SettingsRoute) },
                    onMessage = showMessage,
                )
                historyScreen(onAnalyze = nav::navigateToAnalyze, onMessage = showMessage)
                settingsScreens(nav, onMessage = showMessage)
            }
            LoadifySnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
        if (tab != null) {
            BottomTabBar(
                tabs = Tab.entries.map { TabItem(it.label, it.icon, showDot = it == Tab.ACTIVE && busy) },
                selectedIndex = tab.ordinal,
                onSelect = { index ->
                    when (Tab.entries[index]) {
                        Tab.GET -> nav.navigateToTab(GetRoute)
                        Tab.ACTIVE -> nav.navigateToTab(ActiveRoute())
                        Tab.HISTORY -> nav.navigateToTab(HistoryRoute)
                        Tab.SETTINGS -> nav.navigateToTab(SettingsRoute)
                    }
                },
            )
        }
    }

    if (prompt) {
        NotificationRationale(
            onAllow = {
                viewModel.onPromptAnswered()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onNotNow = viewModel::onPromptAnswered,
        )
    }
}

/** Standard tab switch: one copy of each tab root, each tab keeps its own back stack. */
private fun NavHostController.navigateToTab(route: Any) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

private fun needsNotificationPermission(context: android.content.Context): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED

/** One-screen rationale before the system prompt. "Not now" is a fine answer. */
@Composable
private fun NotificationRationale(onAllow: () -> Unit, onNotNow: () -> Unit) {
    LoadifyBottomSheet(onDismiss = onNotNow) {
        Text(
            "Know when it's saved",
            style = LoadifyTheme.type.title,
            color = LoadifyColors.OnSurface,
            modifier = Modifier.semantics {
                heading()
            },
        )
        Text(
            "Notifications show download progress and tell you when a file is ready or something went wrong. " +
                "Nothing else, and never ads.",
            style = LoadifyTheme.type.body,
            color = LoadifyColors.Muted,
            modifier = Modifier.padding(top = 8.dp, bottom = 20.dp),
        )
        PrimaryButton("Allow notifications", onClick = onAllow)
        GhostButton("Not now", onClick = onNotNow, modifier = Modifier.padding(top = 8.dp))
    }
}
