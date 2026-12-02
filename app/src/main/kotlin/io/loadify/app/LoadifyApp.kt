package io.loadify.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.loadify.core.ui.components.BottomTabBar
import io.loadify.core.ui.components.GhostButton
import io.loadify.core.ui.components.LoadifyBottomSheet
import io.loadify.core.ui.components.LoadifySnackbarHost
import io.loadify.core.ui.components.LocalOnHelp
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

private const val ENTER_MS = 220
private const val EXIT_MS = 120
private const val SLIDE_FRACTION = 12

/** The four tabs and the route class that marks each one's root screen. */
private enum class Tab(val label: String, val icon: LoadifyIcon, val root: KClass<*>) {
    GET("New", LoadifyIcon.Link, GetRoute::class),
    ACTIVE("Downloads", LoadifyIcon.ArrowDownToLine, ActiveRoute::class),
    HISTORY("Saved", LoadifyIcon.Folder, HistoryRoute::class),
    SETTINGS("Settings", LoadifyIcon.Sliders, SettingsRoute::class),
}

/**
 * App root: navigation host, bottom tab bar (only on tab roots; hidden on Analyze, Options, the
 * practice guide and the other flow screens), app-wide snackbars, intent routing, the notification
 * rationale and the app-update sheet.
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
    val update by viewModel.update.collectAsStateWithLifecycle()
    val updateSheet by viewModel.updateSheet.collectAsStateWithLifecycle()
    // Back from "Install unknown apps" or the installer: let the update pipeline continue.
    LifecycleResumeEffect(viewModel) {
        viewModel.onResumed()
        onPauseOrDispose {}
    }
    ObserveEffects(viewModel.installConfirmations) { confirm ->
        if (!startSafely(
                context,
                confirm,
            )
        ) {
            showMessage("Couldn't open Android's installer. Get the update from GitHub.")
        }
    }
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
            val openGuide = remember(nav) { { nav.navigate(GuideRoute) { launchSingleTop = true } } }
            CompositionLocalProvider(LocalOnHelp provides openGuide) {
                NavHost(
                    nav,
                    startDestination = GetRoute,
                    enterTransition = {
                        fadeIn(tween(ENTER_MS)) +
                            slideInHorizontally(tween(ENTER_MS)) { it / SLIDE_FRACTION }
                    },
                    exitTransition = { fadeOut(tween(EXIT_MS)) },
                    popEnterTransition = {
                        fadeIn(tween(ENTER_MS)) + slideInHorizontally(tween(ENTER_MS)) { -it / SLIDE_FRACTION }
                    },
                    popExitTransition = {
                        fadeOut(tween(EXIT_MS)) + slideOutHorizontally(tween(EXIT_MS)) { it / SLIDE_FRACTION }
                    },
                ) {
                    getFlow(
                        nav,
                        GetFlowCallbacks(
                            onQueued = { count ->
                                // Unwind the Get flow first; otherwise Active would be saved as part of
                                // the Get tab's stack and come back when Get is tapped.
                                nav.popBackStack<GetRoute>(inclusive = false)
                                nav.navigateToTab(ActiveRoute())
                                showMessage(if (count > 1) "$count downloads started" else "Download started")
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
                    composable<GuideRoute> { GuideScreen(onClose = { nav.popBackStack() }) }
                }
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

    if (updateSheet) {
        AppUpdateSheet(
            state = update,
            currentVersion = BuildConfig.VERSION_NAME,
            actions = AppUpdateSheetActions(
                onUpdate = viewModel::onUpdate,
                onLater = viewModel::onUpdateSheetClosed,
                onHide = viewModel::onHideUpdateSheet,
                onCancel = viewModel::onCancelUpdate,
                onAllowInstalls = {
                    if (!startSafely(context, viewModel.installPermissionSettings())) {
                        showMessage("Open Settings > Apps > Loadify > Install unknown apps.")
                    }
                },
                onOpenLink = { url ->
                    if (!startSafely(context, Intent(Intent.ACTION_VIEW, url.toUri()))) showMessage(url)
                },
            ),
        )
    } else if (prompt) {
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

/** Starts [intent]; false when no app can handle it (no browser, settings screen removed). */
private fun startSafely(context: Context, intent: Intent): Boolean = try {
    context.startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
}

private fun needsNotificationPermission(context: Context): Boolean =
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
