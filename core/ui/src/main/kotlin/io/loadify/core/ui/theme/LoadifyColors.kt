package io.loadify.core.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Colour tokens (black + magenta + dark magenta + purple). The only place hex
 * values appear; components reference these names.
 *
 * Rules: Magenta at most one filled button per screen; progress is Magenta on [Outline]
 * (Purple while merging/converting); selected = Magenta ring + [SelectedTint]; pressed = [DarkMagenta].
 */
object LoadifyColors {
    val Ink = Color(0xFF0B0A0E)
    val Surface = Color(0xFF15121A)
    val SurfaceHigh = Color(0xFF1E1925)
    val Outline = Color(0xFF2B2433)
    val OutlineStrong = Color(0xFF4A4055)
    val OnSurface = Color(0xFFF1ECF4)
    val Muted = Color(0xFFA59BB0)
    val Magenta = Color(0xFFE23FC4)
    val OnMagenta = Ink
    val DarkMagenta = Color(0xFF8E1F7B)
    val OnDarkMagenta = Color(0xFFFFD9F6)
    val SelectedTint = Color(0xFF2A1530)
    val Purple = Color(0xFF7C5CE6)
    val PurpleText = Color(0xFFB79CFF)
    val Error = Color(0xFFFF6B8A)
    val ErrorContainer = Color(0xFF3A1520)
}
