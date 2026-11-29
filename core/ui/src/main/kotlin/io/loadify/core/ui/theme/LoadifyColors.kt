package io.loadify.core.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Colour tokens: neutral charcoal, off-white, and one amber accent. The only place hex values
 * appear; components reference these names.
 *
 * Rules: Accent is reserved for the one main action on a screen and for download progress;
 * everything else is neutral. Selected = OnSurface (filled or ringed); secondary actions sit on
 * [SurfaceHigh]; pressed accent = [AccentPressed].
 */
object LoadifyColors {
    val Ink = Color(0xFF0D0D0C)
    val Surface = Color(0xFF1C1C1A)
    val SurfaceHigh = Color(0xFF32322E)
    val Outline = Color(0xFF3A3A35)
    val OutlineStrong = Color(0xFF6E6D64)
    val OnSurface = Color(0xFFF3F1E7)
    val Muted = Color(0xFFB5B3A8)
    val Accent = Color(0xFFFFC53D)
    val OnAccent = Ink
    val AccentPressed = Color(0xFFD9A21F)
    val OnAccentPressed = Ink
    val Error = Color(0xFFFF9C8F)
    val ErrorContainer = Color(0xFF2B1714)
}
