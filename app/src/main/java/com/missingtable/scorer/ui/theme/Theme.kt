package com.missingtable.scorer.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/*
 * The web's "Midnight Amber" palette (SB-144/146) as a Material scheme, so the
 * phone and the web are recognisably one product (SB-785). The values are in
 * MtColours.kt, which is copied from missing-table and never edited here.
 *
 * Every role a Material component reads has to be set: one left out falls back
 * to Material's own purple-grey, as cards, dialogs and selected chips did
 * until SB-2229.
 */
internal val DarkColors = darkColorScheme(
    // Not B500, the web's navy: OutlinedButton and TextButton draw their text
    // in primary, and navy on a dark card is 2.0:1. B300 is 6.3:1, and B900 on
    // a filled B300 button is 6.4:1.
    primary = MtBrand.B300,
    onPrimary = MtBrand.B900,
    primaryContainer = MtBrand.B800,
    onPrimaryContainer = MtBrand.B100,
    secondary = MtAccent.A400,
    onSecondary = Color.Black,
    // Selected chips and the selected tab.
    secondaryContainer = MtBrand.B700,
    onSecondaryContainer = MtBrand.B100,
    tertiary = MtAccent.A400,
    onTertiary = Color.Black,
    // Amber panels: the update banner, the match checks, Match of the Day.
    tertiaryContainer = MtAccent.A900,
    onTertiaryContainer = MtAccent.A100,
    background = MtDark.surface,
    onBackground = MtDark.fg,
    surface = MtDark.surface,
    onSurface = MtDark.fg,
    // Striped rows and badges; has to show on the page and on a card.
    surfaceVariant = MtDark.surfaceAlt,
    onSurfaceVariant = MtDark.fgMuted,
    // Cards, sheets, dialogs, menus and the tab bar.
    surfaceContainerLowest = MtDark.surface,
    surfaceContainerLow = MtDark.card,
    surfaceContainer = MtDark.card,
    surfaceContainerHigh = MtDark.card,
    surfaceContainerHighest = MtDark.card,
    // The snackbar, which carries Undo.
    inverseSurface = MtLight.surfaceAlt,
    inverseOnSurface = MtLight.fg,
    inversePrimary = MtBrand.B500,
    outline = MtDark.line,
    outlineVariant = MtDark.line,
    // Red as text. Behind white text use MtColors.dangerSolid.
    error = MtDark.danger,
    onError = MtDark.surface,
    // The shared palette has no pale or deep red for a panel.
    errorContainer = Color(0xFF4C1113),
    onErrorContainer = Color(0xFFFECACA),
)

internal val LightColors = lightColorScheme(
    primary = MtBrand.B600,
    onPrimary = Color.White,
    primaryContainer = MtBrand.B50,
    onPrimaryContainer = MtBrand.B900,
    secondary = MtBrand.B500,
    onSecondary = Color.White,
    secondaryContainer = MtBrand.B100,
    onSecondaryContainer = MtBrand.B900,
    // A400 fails contrast as text on light surfaces — the web keeps A600 for
    // exactly this, so mirror that rather than reusing the accent everywhere.
    tertiary = MtAccent.A600,
    onTertiary = Color.White,
    tertiaryContainer = MtAccent.A100,
    onTertiaryContainer = MtAccent.A900,
    background = MtLight.surface,
    onBackground = MtLight.fg,
    surface = MtLight.card,
    onSurface = MtLight.fg,
    surfaceVariant = MtLight.surfaceAlt,
    onSurfaceVariant = MtLight.fgMuted,
    surfaceContainerLowest = MtLight.card,
    surfaceContainerLow = MtLight.card,
    surfaceContainer = MtLight.card,
    surfaceContainerHigh = MtLight.card,
    surfaceContainerHighest = MtLight.card,
    inverseSurface = MtLight.fg,
    inverseOnSurface = MtLight.surfaceAlt,
    inversePrimary = MtBrand.B300,
    outline = MtLight.line,
    outlineVariant = MtLight.line,
    error = MtLight.danger,
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
)

/** MT's colours that have no Material role. Read them with [mt]. */
@Immutable
data class MtColors(
    /** Good news, as text or an outline. */
    val success: Color,
    /** Needs attention, as text. */
    val warning: Color,
    /** A red fill behind white text: LIVE, overdue, a sending-off. */
    val dangerSolid: Color,
    /** Grass, behind white lines and text. */
    val pitch: Color,
    /** Fills with the text that goes on them: a win, a loss, a draw. */
    val win: Color,
    val onWin: Color,
    val loss: Color,
    val onLoss: Color,
    val draw: Color,
    val onDraw: Color,
) {
    /** Fill and text for a "W" / "L" / "D" badge; anything else reads as a draw. */
    fun result(letter: String): Pair<Color, Color> = when (letter) {
        "W" -> win to onWin
        "L" -> loss to onLoss
        else -> draw to onDraw
    }
}

internal val LightMtColors = MtColors(
    success = MtLight.success,
    warning = MtLight.warning,
    dangerSolid = MtLight.dangerSolid,
    pitch = MtLight.pitch,
    win = MtLight.success,
    onWin = Color.White,
    loss = MtLight.dangerSolid,
    onLoss = Color.White,
    draw = MtLight.line,
    onDraw = MtLight.fg,
)

internal val DarkMtColors = MtColors(
    success = MtDark.success,
    warning = MtDark.warning,
    dangerSolid = MtDark.dangerSolid,
    pitch = MtDark.pitch,
    // White on the dark-mode green is 1.7:1, so the text goes dark instead.
    win = MtDark.success,
    onWin = MtDark.surface,
    loss = MtDark.dangerSolid,
    onLoss = Color.White,
    draw = MtDark.line,
    onDraw = MtDark.fg,
)

private val LocalMtColors = staticCompositionLocalOf { LightMtColors }

val MaterialTheme.mt: MtColors
    @Composable @ReadOnlyComposable
    get() = LocalMtColors.current

/**
 * Amber that marks something on the pitch or picked out of a list: the same in
 * both modes, because the grass is dark in both. Text on it is black.
 */
val MarkerAmber = MtDark.warning

/**
 * Connectivity dot on the live screen. Not the palette's success green: the dot
 * has no label, so green and grey must differ in brightness as well as hue.
 */
object StatusColors {
    val online = Color(0xFF16A34A)
    val offline = Color(0xFF94A3B8)
}

@Composable
fun MtTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalMtColors provides if (darkTheme) DarkMtColors else LightMtColors) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            content = content,
        )
    }
}
