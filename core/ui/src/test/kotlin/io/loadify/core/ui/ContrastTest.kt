package io.loadify.core.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.kotest.matchers.doubles.shouldBeGreaterThanOrEqual
import io.kotest.matchers.doubles.shouldBeLessThan
import io.loadify.core.ui.theme.LoadifyColors
import org.junit.Test

/**
 * Every (text, background) pair the design uses meets WCAG AA (4.5:1). Purple is a
 * fill only; the test also documents why text never sits on it.
 */
class ContrastTest {
    private fun ratio(a: Color, b: Color): Double {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    private val c = LoadifyColors

    /** All text/icon-on-background pairings used by components and screens. */
    private val pairs = mapOf(
        "OnSurface/Ink" to (c.OnSurface to c.Ink),
        "OnSurface/Surface" to (c.OnSurface to c.Surface),
        "OnSurface/SurfaceHigh" to (c.OnSurface to c.SurfaceHigh),
        "OnSurface/SelectedTint" to (c.OnSurface to c.SelectedTint),
        "OnSurface/ErrorContainer" to (c.OnSurface to c.ErrorContainer),
        "Muted/Ink" to (c.Muted to c.Ink),
        "Muted/Surface" to (c.Muted to c.Surface),
        "Muted/SurfaceHigh" to (c.Muted to c.SurfaceHigh),
        "Muted/SelectedTint" to (c.Muted to c.SelectedTint),
        "OnMagenta/Magenta" to (c.OnMagenta to c.Magenta),
        "OnDarkMagenta/DarkMagenta" to (c.OnDarkMagenta to c.DarkMagenta),
        "Magenta/Ink" to (c.Magenta to c.Ink),
        "Magenta/Surface" to (c.Magenta to c.Surface),
        "Magenta/SelectedTint" to (c.Magenta to c.SelectedTint),
        "PurpleText/Ink" to (c.PurpleText to c.Ink),
        "PurpleText/Surface" to (c.PurpleText to c.Surface),
        "Error/Ink" to (c.Error to c.Ink),
        "Error/Surface" to (c.Error to c.Surface),
        "Error/ErrorContainer" to (c.Error to c.ErrorContainer),
    )

    @Test
    fun `every text pair meets WCAG AA`() {
        pairs.forEach { (name, pair) ->
            withClue(name) { ratio(pair.first, pair.second) shouldBeGreaterThanOrEqual 4.5 }
        }
    }

    @Test
    fun `purple is a fill, never a text background`() {
        ratio(c.OnSurface, c.Purple) shouldBeLessThan 4.5
    }

    private inline fun withClue(clue: String, block: () -> Unit) = io.kotest.assertions.withClue(clue, block)
}
