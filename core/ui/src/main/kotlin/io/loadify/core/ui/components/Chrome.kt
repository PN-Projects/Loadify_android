package io.loadify.core.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyDimens
import io.loadify.core.ui.theme.LoadifyShapes
import io.loadify.core.ui.theme.LoadifyTheme

private const val ALPHA_SCRIM = 0.72f
private const val MARK_VIEWPORT = 26f

/** The app mark: Magenta rounded square with the arrow-into-line glyph in Ink. */
@Composable
fun LoadifyMark(modifier: Modifier = Modifier) {
    Canvas(modifier.size(LoadifyDimens.Mark)) {
        val u = size.width / MARK_VIEWPORT
        drawRoundRect(LoadifyColors.Magenta, cornerRadius = CornerRadius(8 * u))
        val glyph = Path().apply {
            moveTo(13 * u, 6 * u)
            lineTo(13 * u, 15 * u)
            moveTo(9 * u, 11 * u)
            lineTo(13 * u, 15 * u)
            lineTo(17 * u, 11 * u)
            moveTo(7 * u, 19 * u)
            lineTo(19 * u, 19 * u)
        }
        drawPath(
            glyph,
            LoadifyColors.Ink,
            style = Stroke(width = 2 * u, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

/** Mark + serif "Loadify" (Get screen header). */
@Composable
fun LoadifyWordmark(modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        LoadifyMark()
        Text("Loadify", style = LoadifyTheme.type.wordmark, color = LoadifyColors.OnSurface)
    }
}

/** 44 dp header row with a serif headline and an optional trailing slot (Active/History/Settings). */
@Composable
fun ScreenHeader(title: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().defaultMinSize(minHeight = LoadifyDimens.HeaderHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            title,
            style = LoadifyTheme.type.headline,
            color = LoadifyColors.OnSurface,
            modifier = Modifier.semantics {
                heading()
            },
        )
        Row(verticalAlignment = Alignment.CenterVertically, content = trailing)
    }
}

/**
 * Bottom sheet with tokens: Surface, top radius 24, hairline drag handle, Ink scrim. Back
 * dismisses it first and focus stays inside (Material behaviour).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoadifyBottomSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        // Hidden ↔ Expanded only: no half-open state (simple, one-purpose sheets).
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
        containerColor = LoadifyColors.Surface,
        contentColor = LoadifyColors.OnSurface,
        scrimColor = LoadifyColors.Ink.copy(alpha = ALPHA_SCRIM),
        shape = LoadifyShapes.Sheet,
        tonalElevation = 0.dp,
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .background(LoadifyColors.OutlineStrong, RoundedCornerShape(2.dp)),
            )
        },
    ) {
        Column(
            Modifier.fillMaxWidth().padding(
                start = LoadifyDimens.ScreenPadding,
                end = LoadifyDimens.ScreenPadding,
                bottom = 24.dp,
            ),
            content = content,
        )
    }
}
