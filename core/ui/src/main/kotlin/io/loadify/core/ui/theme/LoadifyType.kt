package io.loadify.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.loadify.core.ui.R

private const val DISPLAY_OPTICAL_SIZE = 48f

/** Bundled variable fonts: no network font fetch, ever. */
@OptIn(ExperimentalTextApi::class)
object LoadifyFonts {
    /** Headlines and big numbers. */
    val Display = FontFamily(
        Font(
            R.font.bricolage_grotesque,
            FontWeight.ExtraBold,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(FontWeight.ExtraBold.weight),
                FontVariation.Setting("opsz", DISPLAY_OPTICAL_SIZE),
            ),
        ),
    )

    /** Everything else. Plain zeros and open shapes, chosen for easy reading at any age. */
    val Sans = FontFamily(
        listOf(FontWeight.Normal, FontWeight.SemiBold, FontWeight.Bold).map { weight ->
            Font(
                R.font.figtree,
                weight,
                variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
            )
        },
    )
}

/**
 * Type scale. Nothing is smaller than 14 sp. Sizes are in `sp` so the whole UI follows the user's
 * font scale (up to 200 %); containers never fix text heights.
 */
@Immutable
data class LoadifyTypography(
    val display: TextStyle = display(44, 42, letterSpacing = -1.5),
    val headline: TextStyle = display(34, 36, letterSpacing = -1.0),
    val title: TextStyle = display(28, 30, letterSpacing = -0.5),
    val analyzing: TextStyle = display(44, 42, letterSpacing = -1.5),
    val wordmark: TextStyle = display(28, 30, letterSpacing = -0.5),
    val number: TextStyle = display(96, 88, letterSpacing = -3.0),
    val body: TextStyle = sans(17, 23, FontWeight.Normal),
    val bodyStrong: TextStyle = sans(17, 23, FontWeight.Bold),
    val button: TextStyle = sans(20, 24, FontWeight.Bold),
    val ghost: TextStyle = sans(16, 20, FontWeight.Bold),
    val caption: TextStyle = sans(15, 20, FontWeight.Normal),
    val label: TextStyle = sans(16, 20, FontWeight.Bold),
    val tab: TextStyle = sans(14, 16, FontWeight.SemiBold),
    val badge: TextStyle = sans(14, 16, FontWeight.Bold),
) {
    private companion object {
        fun display(size: Int, line: Int, letterSpacing: Double = 0.0) = TextStyle(
            fontFamily = LoadifyFonts.Display,
            fontWeight = FontWeight.ExtraBold,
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
