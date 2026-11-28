package io.loadify.core.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.Flow

/**
 * Collects one-off ViewModel effects (navigation, snackbars, intents) only while the screen is at
 * least STARTED, so a stopped screen never handles them. Effects come from a buffered
 * channel, so nothing is lost while stopped; they are delivered on return.
 */
@Composable
fun <T> ObserveEffects(effects: Flow<T>, onEffect: suspend (T) -> Unit) {
    val owner = LocalLifecycleOwner.current
    val handler by rememberUpdatedState(onEffect)
    LaunchedEffect(effects, owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) { effects.collect { handler(it) } }
    }
}

/**
 * Runs [block] each time the screen is resumed with window focus: the only moment Android lets an
 * app read the clipboard, and the only time Loadify does.
 */
@Composable
fun OnForegroundFocus(block: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val focused = LocalWindowInfo.current.isWindowFocused
    val current by rememberUpdatedState(block)
    LaunchedEffect(owner, focused) {
        if (focused) owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { current() }
    }
}
