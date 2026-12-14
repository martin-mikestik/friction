package dev.martin.friction.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import dev.martin.friction.R

/**
 * Friction's look: "ink and brass". Change colours here (and nowhere else) to re-theme the app;
 * icons are monochrome and tinted from [MaterialTheme.colorScheme].
 */
object Palette {
    val Ink = Color(0xFF111418)
    val Card = Color(0xFF1B1F26)
    val CardHigh = Color(0xFF222731)
    val CardHighest = Color(0xFF282E39)
    val Brass = Color(0xFFE8B44F)
    val OnBrass = Color(0xFF1C1405)
    val Sage = Color(0xFF8FC29A)
    val Slate = Color(0xFF93A8D3)
    val Cream = Color(0xFFECE6DA)
    val Dust = Color(0xFFA39D91)
    val Rose = Color(0xFFE8777E)
    val Line = Color(0xFF353B46)
}

/** IBM Plex Serif (SIL Open Font License, see assets/fonts-LICENSE.txt). */
val Serif = FontFamily(
    Font(R.font.plex_serif_light, FontWeight.Light),
    Font(R.font.plex_serif_regular, FontWeight.Normal),
    Font(R.font.plex_serif_italic, FontWeight.Normal, FontStyle.Italic),
    Font(R.font.plex_serif_medium, FontWeight.Medium),
    Font(R.font.plex_serif_semibold, FontWeight.SemiBold),
    Font(R.font.plex_serif_bold, FontWeight.Bold),
)

private val colors = darkColorScheme(
    primary = Palette.Brass,
    onPrimary = Palette.OnBrass,
    primaryContainer = Color(0xFF4A3912),
    onPrimaryContainer = Palette.Cream,
    secondary = Palette.Sage,
    onSecondary = Palette.Ink,
    tertiary = Palette.Slate,
    onTertiary = Palette.Ink,
    background = Palette.Ink,
    onBackground = Palette.Cream,
    surface = Palette.Ink,
    onSurface = Palette.Cream,
    surfaceVariant = Palette.Card,
    onSurfaceVariant = Palette.Dust,
    surfaceContainerLowest = Palette.Ink,
    surfaceContainerLow = Palette.Card,
    surfaceContainer = Palette.Card,
    surfaceContainerHigh = Palette.CardHigh,
    surfaceContainerHighest = Palette.CardHighest,
    outline = Palette.Line,
    outlineVariant = Color(0xFF262B33),
    error = Palette.Rose,
    onError = Palette.Ink,
)

private fun TextStyle.serif() = copy(fontFamily = Serif)

private val typography = Typography().let { t ->
    Typography(
        displayLarge = t.displayLarge.serif(), displayMedium = t.displayMedium.serif(), displaySmall = t.displaySmall.serif(),
        headlineLarge = t.headlineLarge.serif(), headlineMedium = t.headlineMedium.serif(), headlineSmall = t.headlineSmall.serif(),
        titleLarge = t.titleLarge.serif(), titleMedium = t.titleMedium.serif(), titleSmall = t.titleSmall.serif(),
        bodyLarge = t.bodyLarge.serif(), bodyMedium = t.bodyMedium.serif(), bodySmall = t.bodySmall.serif(),
        labelLarge = t.labelLarge.serif(), labelMedium = t.labelMedium.serif(), labelSmall = t.labelSmall.serif(),
    )
}

@Composable
fun FrictionTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
}
