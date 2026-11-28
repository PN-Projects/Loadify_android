package io.loadify.core.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.icons.LoadifyIconView
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyDimens
import io.loadify.core.ui.theme.LoadifyShapes
import io.loadify.core.ui.theme.LoadifyTheme

private const val BADGE_ALPHA = 0.9f

/**
 * Thumbnail: flat SurfaceHigh placeholder with a category icon (no shimmer), the
 * remote image when it loads, duration badge bottom-right, optional centred play glyph (Options
 * preview only). Coil keeps a bounded, clearable cache.
 */
@Composable
fun Thumbnail(
    url: String?,
    fallbackIcon: LoadifyIcon,
    modifier: Modifier = Modifier,
    shape: Shape = LoadifyShapes.ListThumb,
    duration: String? = null,
    showPlay: Boolean = false,
    iconTint: androidx.compose.ui.graphics.Color = LoadifyColors.Muted,
) {
    Box(modifier.clip(shape).background(LoadifyColors.SurfaceHigh), contentAlignment = Alignment.Center) {
        // With the play glyph shown (Options preview) the category icon would sit underneath it.
        val placeholder = @Composable {
            if (!showPlay) LoadifyIconView(fallbackIcon, contentDescription = null, tint = iconTint)
        }
        if (url == null) {
            placeholder()
        } else {
            SubcomposeAsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                loading = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { placeholder() } },
                error = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { placeholder() } },
            )
        }
        if (showPlay) PlayGlyph(Modifier.align(Alignment.Center))
        duration?.let {
            Text(
                it,
                style = LoadifyTheme.type.caption.copy(fontSize = LoadifyTheme.type.caption.fontSize * 0.92f),
                color = LoadifyColors.OnSurface,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
                    .background(LoadifyColors.Ink.copy(alpha = BADGE_ALPHA), LoadifyShapes.DurationBadge)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

/** 56 dp list thumbnail with the category icon. */
@Composable
fun ListThumbnail(
    url: String?,
    fallbackIcon: LoadifyIcon,
    modifier: Modifier = Modifier,
    size: Dp = LoadifyDimens.ThumbList,
) {
    Thumbnail(url, fallbackIcon, modifier.size(size))
}

@Composable
private fun PlayGlyph(modifier: Modifier) {
    Canvas(modifier.size(44.dp)) {
        val stroke = 1.dp.toPx()
        drawCircle(LoadifyColors.Muted, radius = size.minDimension / 2 - stroke, style = Stroke(stroke))
        val w = size.width
        val triangle = Path().apply {
            moveTo(w * 18 / 44, w * 14 / 44)
            lineTo(w * 30 / 44, w * 22 / 44)
            lineTo(w * 18 / 44, w * 30 / 44)
            close()
        }
        drawPath(triangle, LoadifyColors.Muted)
    }
}
