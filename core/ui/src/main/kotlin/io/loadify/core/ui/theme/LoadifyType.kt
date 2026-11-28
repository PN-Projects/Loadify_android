package io.loadify.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.loadify.core.ui.R

/** Bundled fonts: no network font fetch, ever. */
object LoadifyFonts {
    val Serif = FontFamily(Font(R.font.instrument_serif_regular, FontWeight.Normal))
    val Sans = FontFamily(
        Font(R.font.dm_sans_regular, FontWeight.Normal),
        Font(R.font.dm_sans_medium, FontWeight.Medium),
    )
}

/**
 * Type scale. Sizes are in `sp` so the whole UI follows the user's font scale
 * (up to 200 %); containers never fix text heights.
 */
@Immutable
data class LoadifyTypography(
    val display: TextStyle = serif(46, 47, letterSpacing = -0.5),
    val headline: TextStyle = serif(34, 36),
    val title: TextStyle = serif(26, 29),
    val analyzing: TextStyle = serif(44, 46),
    val wordmark: TextStyle = serif(28, 30),
    val body: TextStyle = sans(15, 21, FontWeight.Normal),
    val bodyStrong: TextStyle = sans(15, 21, FontWeight.Medium),
    val button: TextStyle = sans(16, 20, FontWeight.Medium),
    val ghost: TextStyle = sans(14, 18, FontWeight.Medium),
    val caption: TextStyle = sans(13, 18, FontWeight.Normal),
    val label: TextStyle = sans(12, 16, FontWeight.Medium).copy(letterSpacing = 0.08.em),
    val tab: TextStyle = sans(11, 14, FontWeight.Medium),
    val badge: TextStyle = sans(10, 14, FontWeight.Medium).copy(letterSpacing = 0.06.em),
) {
    private companion object {
        fun serif(size: Int, line: Int, letterSpacing: Double = 0.0) = TextStyle(
            fontFamily = LoadifyFonts.Serif,
            fontWeight = FontWeight.Normal,
            fontSize = size.sp,
            lineHeight = line.sp,
            letterSpacing = letterSpacing.sp,
        )

        fun sans(size: Int, line: Int, weight: FontWeight) = TextStyle(
            fontFamily = LoadifyFonts.Sans,
            fontWeight = weight,
            fontSize = size.sp,
            lineHeight = line.sp,
        )
    }
}
