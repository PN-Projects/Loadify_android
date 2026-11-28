package io.loadify.core.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Material 3 is only the behaviour base; every role maps to a Loadify token.
 * Dynamic colour is never used and v1 is dark-only. Text is never placed on Purple
 * (it is a progress/accent fill only): OnSurface on Purple fails WCAG AA.
 */
internal val LoadifyColorScheme: ColorScheme = darkColorScheme(
    primary = LoadifyColors.Magenta,
    onPrimary = LoadifyColors.OnMagenta,
    primaryContainer = LoadifyColors.DarkMagenta,
    onPrimaryContainer = LoadifyColors.OnDarkMagenta,
    secondary = LoadifyColors.Purple,
    onSecondary = LoadifyColors.OnSurface,
    tertiary = LoadifyColors.PurpleText,
    background = LoadifyColors.Ink,
    onBackground = LoadifyColors.OnSurface,
    surface = LoadifyColors.Surface,
    onSurface = LoadifyColors.OnSurface,
    surfaceVariant = LoadifyColors.SurfaceHigh,
    onSurfaceVariant = LoadifyColors.Muted,
    // Tonal elevation tints are disabled by mapping every container role to flat tokens.
    surfaceTint = LoadifyColors.Ink,
    surfaceContainerLowest = LoadifyColors.Ink,
    surfaceContainerLow = LoadifyColors.Surface,
    surfaceContainer = LoadifyColors.Surface,
    surfaceContainerHigh = LoadifyColors.SurfaceHigh,
    surfaceContainerHighest = LoadifyColors.SurfaceHigh,
    outline = LoadifyColors.Outline,
    outlineVariant = LoadifyColors.OutlineStrong,
    error = LoadifyColors.Error,
    onError = LoadifyColors.Ink,
    errorContainer = LoadifyColors.ErrorContainer,
    onErrorContainer = LoadifyColors.Error,
    scrim = LoadifyColors.Ink,
)

/** The Loadify type scale, available to every component. */
val LocalLoadifyType = staticCompositionLocalOf { LoadifyTypography() }

/** Shorthand used by components: `LoadifyTheme.type.body`. */
object LoadifyTheme {
    val type: LoadifyTypography
        @Composable get() = LocalLoadifyType.current
}

/**
 * Root theme for every Loadify screen and preview. Clickables use a quiet OnSurface ripple (no
 * purple ripples); default content colour is OnSurface.
 */
@Composable
fun LoadifyTheme(content: @Composable () -> Unit) {
    val type = LoadifyTypography()
    MaterialTheme(
        colorScheme = LoadifyColorScheme,
        typography = Typography(bodyLarge = type.body, bodyMedium = type.body, labelLarge = type.ghost),
    ) {
        CompositionLocalProvider(
            LocalLoadifyType provides type,
            LocalContentColor provides LoadifyColors.OnSurface,
            LocalIndication provides ripple(color = LoadifyColors.OnSurface),
            content = content,
        )
    }
}
