package io.loadify.feature.get.analyze

import android.content.ClipData
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.loadify.core.model.AppError
import io.loadify.core.model.ErrorAction
import io.loadify.core.ui.components.ErrorBanner
import io.loadify.core.ui.components.GhostButton
import io.loadify.core.ui.components.HairlineProgress
import io.loadify.core.ui.components.LoadifyCard
import io.loadify.core.ui.components.PrimaryButton
import io.loadify.core.ui.components.SecondaryButton
import io.loadify.core.ui.components.Step
import io.loadify.core.ui.components.StepList
import io.loadify.core.ui.components.StepState
import io.loadify.core.ui.components.TopBar
import io.loadify.core.ui.components.rememberReducedMotion
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.icons.LoadifyIconView
import io.loadify.core.ui.platform.ObserveEffects
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyDimens
import io.loadify.core.ui.theme.LoadifyShapes
import io.loadify.core.ui.theme.LoadifyTheme
import kotlinx.coroutines.launch

@Composable
internal fun AnalyzeRoute(
    onOptions: (String) -> Unit,
    onPlaylist: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onClose: () -> Unit,
    onMessage: (String) -> Unit,
    viewModel: AnalyzeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    // Back = Cancel: kills the probe before leaving.
    BackHandler(onBack = viewModel::onCancel)
    ObserveEffects(viewModel.effect) { effect ->
        when (effect) {
            is AnalyzeEffect.Options -> onOptions(effect.probeKey)
            is AnalyzeEffect.Playlist -> onPlaylist(effect.probeKey)
            AnalyzeEffect.OpenSettings -> onOpenSettings()
            AnalyzeEffect.Close -> onClose()
        }
    }
    AnalyzeScreen(
        state = state,
        onCancel = viewModel::onCancel,
        onErrorAction = viewModel::onErrorAction,
        onCopyDetails = {
            state.errorDetails?.let { text ->
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Loadify error", text)))
                    onMessage("Details copied")
                }
            }
        },
    )
}

/** Analyzing. Stateless. */
@Composable
internal fun AnalyzeScreen(
    state: AnalyzeUiState,
    onCancel: () -> Unit,
    onErrorAction: () -> Unit,
    onCopyDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxSize().padding(
            horizontal = LoadifyDimens.ScreenPadding,
        ).padding(top = LoadifyDimens.TopPadding),
    ) {
        TopBar("Cancel", LoadifyIcon.X, onCancel)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text(
                text = if (state.error == null) state.headline else "We couldn't read\nthis link",
                style = LoadifyTheme.type.analyzing,
                color = LoadifyColors.OnSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 40.dp, bottom = 16.dp)
                    .semantics {
                        heading()
                        liveRegion = LiveRegionMode.Polite
                    },
            )
            LinkCard(state.linkLabel)
            val error = state.error
            if (error == null) {
                HairlineProgress(
                    progressOf(state.phase),
                    Modifier.padding(vertical = 24.dp),
                    height = LoadifyDimens.BigProgressHeight,
                )
                LoadifyCard(padding = 0.dp) {
                    StepList(
                        stepsOf(state.phase),
                        Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
                        animate = !rememberReducedMotion(),
                    )
                }
            } else {
                Column(
                    Modifier.fillMaxWidth().padding(top = 20.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    LoadifyIconView(
                        LoadifyIcon.Alert,
                        contentDescription = null,
                        size = 56.dp,
                        tint = LoadifyColors.Error,
                    )
                    Text(error.title, style = LoadifyTheme.type.title, color = LoadifyColors.OnSurface)
                    Text(
                        error.message,
                        style = LoadifyTheme.type.body,
                        color = LoadifyColors.OnSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                    actionLabel(error)?.let { PrimaryButton(it, onClick = onErrorAction) }
                    SecondaryButton("Use a different link", onClick = onCancel)
                    GhostButton("Copy details to send to someone", onClick = onCopyDetails, icon = LoadifyIcon.Copy)
                }
            }
        }
        Text(
            "This happens on your phone. Nothing is sent to us.",
            style = LoadifyTheme.type.caption,
            color = LoadifyColors.Muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 28.dp),
        )
    }
}

@Composable
private fun LinkCard(label: String, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .background(LoadifyColors.Surface, LoadifyShapes.Card)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LoadifyIconView(LoadifyIcon.Link, contentDescription = null, tint = LoadifyColors.Muted)
        Column {
            Text("Your link", style = LoadifyTheme.type.caption, color = LoadifyColors.Muted)
            Text(
                label,
                style = LoadifyTheme.type.bodyStrong,
                color = LoadifyColors.OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The probe answers "page found" and "formats listed" together; the preview is the third step. */
private const val STEPS_DONE_AFTER_PROBE = 2
private const val STEPS_DONE_AFTER_PREVIEW = 3
private const val PROGRESS_PREVIEW = 0.55f
private const val PROGRESS_ESTIMATING = 0.8f

private val STEP_LABELS = listOf("Finding the page", "Finding the video", "Getting a preview", "Working out file sizes")

/** Steps per phase: the probe yields the first two together, then preview, then sizes. */
private fun stepsOf(phase: AnalyzePhase): List<Step> {
    val done = when (phase) {
        AnalyzePhase.PROBING -> 0
        AnalyzePhase.PREVIEW -> STEPS_DONE_AFTER_PROBE
        AnalyzePhase.ESTIMATING -> STEPS_DONE_AFTER_PREVIEW
        AnalyzePhase.DONE -> STEP_LABELS.size
    }
    return STEP_LABELS.mapIndexed { i, label ->
        Step(
            label,
            when {
                i < done -> StepState.DONE
                i == done -> StepState.ACTIVE
                else -> StepState.PENDING
            },
        )
    }
}

/** Indeterminate while the site is read (its duration is unknown), then step-based. */
private fun progressOf(phase: AnalyzePhase): Float? = when (phase) {
    AnalyzePhase.PROBING -> null
    AnalyzePhase.PREVIEW -> PROGRESS_PREVIEW
    AnalyzePhase.ESTIMATING -> PROGRESS_ESTIMATING
    AnalyzePhase.DONE -> 1f
}

private fun actionLabel(error: AppError): String? = when (error.action) {
    ErrorAction.Retry -> "Try again"
    ErrorAction.UpdateEngine -> "Update engine"
    ErrorAction.OpenSettings -> "Open settings"
    ErrorAction.FreeSpace, ErrorAction.PickNewLocation, ErrorAction.None -> null
}

@Preview(widthDp = 390, heightDp = 844, showBackground = true, backgroundColor = 0xFF0D0D0C)
@Composable
private fun AnalyzePreview() {
    LoadifyTheme {
        AnalyzeScreen(AnalyzeUiState("youtu.be/Ab3kQ9", AnalyzePhase.PREVIEW), {}, {}, {})
    }
}

@Preview(widthDp = 390, heightDp = 844, showBackground = true, backgroundColor = 0xFF0D0D0C)
@Composable
private fun AnalyzeErrorPreview() {
    LoadifyTheme {
        AnalyzeScreen(
            AnalyzeUiState("instagram.com/reel/C1", error = AppError.LoginRequired(), errorDetails = "LOGIN_REQUIRED"),
            {},
            {},
            {},
        )
    }
}
