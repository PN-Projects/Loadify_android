package io.loadify.feature.queue

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.loadify.core.model.ErrorAction
import io.loadify.core.ui.components.GhostButton
import io.loadify.core.ui.components.ListThumbnail
import io.loadify.core.ui.components.LoadifyBottomSheet
import io.loadify.core.ui.components.MediaRow
import io.loadify.core.ui.components.PrimaryButton
import io.loadify.core.ui.components.SecondaryButton
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.icons.LoadifyIconView
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyShapes
import io.loadify.core.ui.theme.LoadifyTheme
import kotlin.math.roundToInt

private const val DRAG_ALPHA = 0.92f
private const val DRAG_Z = 1f

/**
 * A Waiting row. Long-press starts a drag (the handle appears while dragging); the
 * drop index comes from the drag distance over the row height, and only the drop writes priority.
 * TalkBack users get "Move up" / "Move down" actions instead of the gesture.
 */
@Composable
internal fun WaitingItem(row: WaitingRow, index: Int, count: Int, onRemove: () -> Unit, onMove: (Int, Int) -> Unit) {
    val haptics = LocalHapticFeedback.current
    var dragging by remember { mutableStateOf(false) }
    var offset by remember { mutableFloatStateOf(0f) }
    var height by remember { mutableIntStateOf(1) }
    val moves = buildList {
        if (index > 0) add(CustomAccessibilityAction("Move up") { onMove(index, index - 1).let { true } })
        if (index < count - 1) add(CustomAccessibilityAction("Move down") { onMove(index, index + 1).let { true } })
    }
    MediaRow(
        title = row.title,
        meta = row.meta,
        modifier = Modifier
            .zIndex(if (dragging) DRAG_Z else 0f)
            .graphicsLayer { translationY = if (dragging) offset else 0f }
            .then(
                if (dragging) {
                    Modifier.background(
                        LoadifyColors.SurfaceHigh,
                        LoadifyShapes.ListThumb,
                    ).alpha(DRAG_ALPHA)
                } else {
                    Modifier
                },
            )
            .onSizeChanged { height = it.height.coerceAtLeast(1) }
            .semantics { customActions = moves }
            .pointerInput(row.key, index, count) {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        dragging = true
                        offset = 0f
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        offset += amount.y
                    },
                    onDragEnd = {
                        val target = (index + (offset / height).roundToInt()).coerceIn(0, count - 1)
                        dragging = false
                        offset = 0f
                        if (target != index) onMove(index, target)
                    },
                    onDragCancel = {
                        dragging = false
                        offset = 0f
                    },
                )
            },
        thumbnail = { ListThumbnail(row.thumbnailUrl, if (row.isAudio) LoadifyIcon.Music else LoadifyIcon.Video) },
    ) {
        if (dragging) {
            LoadifyIconView(LoadifyIcon.List, contentDescription = null, tint = LoadifyColors.Muted)
        } else {
            GhostButton("Remove", onClick = onRemove, icon = LoadifyIcon.X, contentDescription = "Remove ${row.title}")
        }
    }
}

@Composable
internal fun CancelSheet(prompt: CancelPrompt, onConfirm: () -> Unit, onKeep: () -> Unit) {
    LoadifyBottomSheet(onDismiss = onKeep) {
        Text(
            "Stop this download?",
            style = LoadifyTheme.type.title,
            color = LoadifyColors.OnSurface,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            "“${prompt.title}” is ${prompt.percent}% done. Stopping throws away what's been downloaded. " +
                "Pausing keeps it for later.",
            style = LoadifyTheme.type.body,
            color = LoadifyColors.OnSurface,
            modifier = Modifier.padding(top = 8.dp, bottom = 20.dp),
        )
        PrimaryButton("Keep downloading", onClick = onKeep)
        SecondaryButton(
            "Stop and delete",
            onClick = onConfirm,
            danger = true,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

/** Failure sheet: plain cause, one suggested fix, copyable details, log tail. */
@Composable
internal fun FailureSheet(
    failure: FailureDetails,
    onAction: () -> Unit,
    onDismissJob: () -> Unit,
    onCopy: () -> Unit,
    onClose: () -> Unit,
) {
    var showLog by rememberSaveable { mutableStateOf(false) }
    LoadifyBottomSheet(onDismiss = onClose) {
        Text(
            failure.errorTitle,
            style = LoadifyTheme.type.title,
            color = LoadifyColors.OnSurface,
            modifier = Modifier.semantics {
                heading()
            },
        )
        Text(failure.title, style = LoadifyTheme.type.caption, color = LoadifyColors.Muted, maxLines = 1)
        Text(
            failure.message,
            style = LoadifyTheme.type.body,
            color = LoadifyColors.OnSurface,
            modifier = Modifier.padding(top = 12.dp),
        )
        actionLabel(failure.action)?.let {
            PrimaryButton(it, onClick = onAction, modifier = Modifier.padding(top = 20.dp))
        }
        SecondaryButton("Remove it from the list", onClick = onDismissJob, modifier = Modifier.padding(top = 10.dp))
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton("Copy details", onClick = onCopy, icon = LoadifyIcon.Copy)
            if (failure.logTail != null) {
                GhostButton(if (showLog) "Hide details" else "Technical details", onClick = {
                    showLog = !showLog
                }, icon = LoadifyIcon.FileText)
            }
        }
        if (showLog && failure.logTail != null) {
            Text(
                failure.logTail,
                style = LoadifyTheme.type.caption.copy(fontFamily = FontFamily.Monospace),
                color = LoadifyColors.Muted,
                softWrap = false,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .fillMaxWidth()
                    .background(LoadifyColors.Ink, LoadifyShapes.ListThumb)
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp),
            )
        }
    }
}

private fun actionLabel(action: ErrorAction): String? = when (action) {
    ErrorAction.Retry -> "Try again"
    ErrorAction.UpdateEngine -> "Update engine and retry"
    ErrorAction.PickNewLocation -> "Choose a folder"
    ErrorAction.FreeSpace -> "Free up space"
    ErrorAction.OpenSettings -> "Open settings"
    ErrorAction.None -> null
}
