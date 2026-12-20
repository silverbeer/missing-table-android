package com.missingtable.scorer.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Text has to be readable on a touchline in bright light (SB-2229). */
class ThemeContrastTest {
    private val modes = listOf(
        Triple("light", LightColors, LightMtColors),
        Triple("dark", DarkColors, DarkMtColors),
    )

    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    private fun readable(what: String, text: Color, on: Color) {
        val ratio = contrast(text, on)
        assertTrue("$what is $ratio:1", ratio >= 4.5f)
    }

    @Test
    fun `text is readable on its own fill`() = modes.forEach { (mode, c, mt) ->
        readable("$mode onPrimary", c.onPrimary, c.primary)
        readable("$mode onPrimaryContainer", c.onPrimaryContainer, c.primaryContainer)
        readable("$mode onSecondaryContainer", c.onSecondaryContainer, c.secondaryContainer)
        readable("$mode onTertiary", c.onTertiary, c.tertiary)
        readable("$mode onTertiaryContainer", c.onTertiaryContainer, c.tertiaryContainer)
        readable("$mode onError", c.onError, c.error)
        readable("$mode onErrorContainer", c.onErrorContainer, c.errorContainer)
        readable("$mode muted text on a stripe", c.onSurfaceVariant, c.surfaceVariant)
        readable("$mode snackbar", c.inverseOnSurface, c.inverseSurface)
        readable("$mode snackbar action", c.inversePrimary, c.inverseSurface)
        readable("$mode win", mt.onWin, mt.win)
        readable("$mode loss", mt.onLoss, mt.loss)
        readable("$mode draw", mt.onDraw, mt.draw)
        readable("$mode white on dangerSolid", Color.White, mt.dangerSolid)
        readable("$mode white on the pitch", Color.White, mt.pitch)
    }

    @Test
    fun `coloured text is readable on the page and on a card`() = modes.forEach { (mode, c, mt) ->
        for ((where, on) in listOf("page" to c.background, "card" to c.surfaceContainerHighest)) {
            readable("$mode primary on the $where", c.primary, on)
            readable("$mode tertiary on the $where", c.tertiary, on)
            readable("$mode error on the $where", c.error, on)
            readable("$mode success on the $where", mt.success, on)
            readable("$mode warning on the $where", mt.warning, on)
            readable("$mode muted text on the $where", c.onSurfaceVariant, on)
        }
    }

    @Test
    fun `stripes and lines differ from the page and from a card`() = modes.forEach { (mode, c, _) ->
        for (on in listOf(c.background, c.surfaceContainerHighest)) {
            assertTrue("$mode stripe", c.surfaceVariant != on)
            assertTrue("$mode line", contrast(c.outlineVariant, on) > contrast(c.surfaceVariant, on))
        }
    }

    /** A role left out of the scheme falls back to Material's purple-grey. */
    @Test
    fun `cards and lines use the palette, not Material's defaults`() {
        fun roles(c: ColorScheme) = listOf(c.surfaceContainer, c.surfaceContainerHighest, c.surfaceVariant, c.outlineVariant)
        assertEquals(listOf(MtDark.card, MtDark.card, MtDark.surfaceAlt, MtDark.line), roles(DarkColors))
        assertEquals(listOf(MtLight.card, MtLight.card, MtLight.surfaceAlt, MtLight.line), roles(LightColors))
    }
}
