package io.loadify.core.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.icons.LoadifyIconView
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyDimens
import io.loadify.core.ui.theme.LoadifyTheme

private const val ANNOUNCE_STEP = 0.1f
private const val INDETERMINATE_MS = 1_200
private const val INDETERMINATE_SEGMENT = 0.3f
private const val LOADER_MS = 1_000
private const val FULL_TURN = 360f

/**
 * Rounded progress bar: SurfaceHigh track, Accent fill (pass [color] = OnSurface while
 * merging/converting). `null` [progress] animates an indeterminate segment. Width animates over
 * 300 ms; accessibility announces in 10 % steps, not every tick.
 */
@Composable
fun HairlineProgress(
    progress: Float?,
    modifier: Modifier = Modifier,
    color: Color = LoadifyColors.Accent,
    height: Dp = LoadifyDimens.ProgressHeight,
) {
    val target = progress?.coerceIn(0f, 1f)
    val animated by animateFloatAsState(target ?: 0f, tween(durationMillis = 300), label = "progress")
    val sweep = rememberInfiniteTransition(label = "indeterminate")
    val offset by sweep.animateFloat(
        initialValue = -INDETERMINATE_SEGMENT,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(INDETERMINATE_MS, easing = LinearEasing), RepeatMode.Restart),
        label = "offset",
    )
    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .semantics {
                progressBarRangeInfo = if (target == null) {
                    ProgressBarRangeInfo.Indeterminate
                } else {
                    // Quantised so TalkBack announces 10 % steps instead of every tick.
                    ProgressBarRangeInfo(((target / ANNOUNCE_STEP).toInt() * ANNOUNCE_STEP), 0f..1f)
                }
            },
    ) {
        val radius = CornerRadius(size.height / 2)
        drawRoundRect(LoadifyColors.SurfaceHigh, cornerRadius = radius)
        if (target == null) {
            val start = (offset * size.width).coerceAtLeast(0f)
            val end = ((offset + INDETERMINATE_SEGMENT) * size.width).coerceAtMost(size.width)
            if (end > start) drawRoundRect(color, Offset(start, 0f), Size(end - start, size.height), radius)
        } else if (animated > 0f) {
            drawRoundRect(color, size = Size(size.width * animated, size.height), cornerRadius = radius)
        }
    }
}

enum class StepState { DONE, ACTIVE, PENDING }

@Immutable
data class Step(val label: String, val state: StepState)

/**
 * Analyzing steps: ✓ done, rotating loader and bold text for the active step (static when
 * animations are reduced), ○ pending in OutlineStrong with Muted text.
 */
@Composable
fun StepList(steps: List<Step>, modifier: Modifier = Modifier, animate: Boolean = true) {
    val spin = rememberInfiniteTransition(label = "loader")
    val angle by spin.animateFloat(
        0f,
        FULL_TURN,
        infiniteRepeatable(tween(LOADER_MS, easing = LinearEasing)),
        label = "angle",
    )
    Column(modifier) {
        steps.forEach { step ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                when (step.state) {
                    StepState.DONE -> LoadifyIconView(
                        LoadifyIcon.Check,
                        contentDescription = null,
                        tint = LoadifyColors.OnSurface,
                    )

                    StepState.ACTIVE -> LoadifyIconView(
                        LoadifyIcon.Loader,
                        contentDescription = null,
                        tint = LoadifyColors.OnSurface,
                        modifier = if (animate) Modifier.rotate(angle) else Modifier,
                    )

                    StepState.PENDING -> LoadifyIconView(
                        LoadifyIcon.Circle,
                        contentDescription = null,
                        tint = LoadifyColors.OutlineStrong,
                    )
                }
                Text(
                    step.label,
                    style = if (step.state ==
                        StepState.ACTIVE
                    ) {
                        LoadifyTheme.type.bodyStrong
                    } else {
                        LoadifyTheme.type.body
                    },
                    color = if (step.state == StepState.PENDING) LoadifyColors.Muted else LoadifyColors.OnSurface,
                )
            }
        }
    }
}
