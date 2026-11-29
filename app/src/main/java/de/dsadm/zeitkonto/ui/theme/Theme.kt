package de.dsadm.zeitkonto.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Farbwelt „Graphit + Orange“: fast monochrom, ein warmer Akzent für Stempeln und Status.
 * Feste Palette (kein Dynamic Color), damit App, Widget und Logo zusammenpassen.
 * Kontraste: Text auf Flächen ≥ 7:1, Akzent mit Beschriftung ≥ 4.5:1 (WCAG AA).
 */

private val OrangeHell = Color(0xFFC2560F)
private val OrangeDunkel = Color(0xFFFFA266)

val HellesSchema: ColorScheme = lightColorScheme(
    primary = OrangeHell,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFE2D1),
    onPrimaryContainer = Color(0xFF3A1600),
    secondary = Color(0xFF55575D),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE3E3E6),
    onSecondaryContainer = Color(0xFF1B1C1F),
    tertiary = Color(0xFF3F6B5A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD5EADF),
    onTertiaryContainer = Color(0xFF0C2018),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    background = Color(0xFFF7F7F6),
    onBackground = Color(0xFF1B1B1D),
    surface = Color(0xFFF7F7F6),
    onSurface = Color(0xFF1B1B1D),
    surfaceVariant = Color(0xFFE6E6E8),
    onSurfaceVariant = Color(0xFF5C5D62),
    surfaceTint = Color(0xFF55575D),
    surfaceBright = Color(0xFFF7F7F6),
    surfaceDim = Color(0xFFDCDCDB),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F1F0),
    surfaceContainer = Color(0xFFEBEBEA),
    surfaceContainerHigh = Color(0xFFE5E5E4),
    surfaceContainerHighest = Color(0xFFDFDFDE),
    outline = Color(0xFF8C8D92),
    outlineVariant = Color(0xFFD3D3D6),
    inverseSurface = Color(0xFF2F3033),
    inverseOnSurface = Color(0xFFF1F1F2),
    inversePrimary = OrangeDunkel,
    scrim = Color(0xFF000000),
)

val DunklesSchema: ColorScheme = darkColorScheme(
    primary = OrangeDunkel,
    onPrimary = Color(0xFF3A1700),
    primaryContainer = Color(0xFF5C2A08),
    onPrimaryContainer = Color(0xFFFFDCC7),
    secondary = Color(0xFFC3C4C9),
    onSecondary = Color(0xFF2C2D31),
    secondaryContainer = Color(0xFF3A3B40),
    onSecondaryContainer = Color(0xFFE3E3E7),
    tertiary = Color(0xFF9DD1BA),
    onTertiary = Color(0xFF0E3326),
    tertiaryContainer = Color(0xFF26493B),
    onTertiaryContainer = Color(0xFFD5EADF),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
    background = Color(0xFF121214),
    onBackground = Color(0xFFE5E5E7),
    surface = Color(0xFF121214),
    onSurface = Color(0xFFE5E5E7),
    surfaceVariant = Color(0xFF2E2F33),
    onSurfaceVariant = Color(0xFFB5B6BB),
    surfaceTint = Color(0xFFC3C4C9),
    surfaceBright = Color(0xFF38393D),
    surfaceDim = Color(0xFF121214),
    surfaceContainerLowest = Color(0xFF0C0C0E),
    surfaceContainerLow = Color(0xFF1A1A1D),
    surfaceContainer = Color(0xFF1E1E21),
    surfaceContainerHigh = Color(0xFF28292C),
    surfaceContainerHighest = Color(0xFF333437),
    outline = Color(0xFF8A8B90),
    outlineVariant = Color(0xFF414246),
    inverseSurface = Color(0xFFE5E5E7),
    inverseOnSurface = Color(0xFF2F3033),
    inversePrimary = OrangeHell,
    scrim = Color(0xFF000000),
)

/**
 * Zusätzliche Farben außerhalb des Material-Schemas: Plus/Minus beim Saldo (dezent, nicht
 * signalrot/-grün) und ruhige Inhaltsflächen (hell: weiß auf Off-White, dunkel: etwas heller als der Grund).
 */
@Immutable
data class ZusatzFarben(val positiv: Color, val negativ: Color, val flaeche: Color, val flaecheRand: Color)

private val ZusatzHell = ZusatzFarben(
    positiv = Color(0xFF2F6B4F),
    negativ = Color(0xFFA8322A),
    flaeche = Color(0xFFFFFFFF),
    flaecheRand = Color(0xFFE6E6E8),
)
private val ZusatzDunkel = ZusatzFarben(
    positiv = Color(0xFF8FCFAE),
    negativ = Color(0xFFF0A49C),
    flaeche = Color(0xFF1C1C1F),
    flaecheRand = Color(0xFF2C2D31),
)

val LocalZusatzFarben = staticCompositionLocalOf { ZusatzHell }

/** Ziffern gleich breit, damit Uhrzeiten und Salden beim Hochzählen nicht springen. */
private const val TABELLENZIFFERN = "tnum"

private val Basis = Typography()

val ZeitkontoTypografie = Typography(
    displayLarge = Basis.displayLarge.copy(fontWeight = FontWeight.Light, fontFeatureSettings = TABELLENZIFFERN, letterSpacing = (-1).sp),
    displayMedium = Basis.displayMedium.copy(fontWeight = FontWeight.Light, fontFeatureSettings = TABELLENZIFFERN),
    displaySmall = Basis.displaySmall.copy(fontFeatureSettings = TABELLENZIFFERN),
    headlineLarge = Basis.headlineLarge.copy(fontFeatureSettings = TABELLENZIFFERN),
    headlineMedium = Basis.headlineMedium.copy(fontFeatureSettings = TABELLENZIFFERN),
    headlineSmall = Basis.headlineSmall.copy(fontWeight = FontWeight.Medium, fontFeatureSettings = TABELLENZIFFERN),
    titleLarge = Basis.titleLarge.copy(fontWeight = FontWeight.Medium),
    titleMedium = Basis.titleMedium.copy(fontFeatureSettings = TABELLENZIFFERN),
    titleSmall = Basis.titleSmall.copy(fontFeatureSettings = TABELLENZIFFERN),
    bodyLarge = Basis.bodyLarge.copy(fontFeatureSettings = TABELLENZIFFERN),
    bodyMedium = Basis.bodyMedium.copy(fontFeatureSettings = TABELLENZIFFERN),
    bodySmall = Basis.bodySmall,
    labelLarge = Basis.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    labelMedium = Basis.labelMedium.copy(fontWeight = FontWeight.SemiBold),
    labelSmall = Basis.labelSmall,
)

/** Kleine Überschrift über Abschnitten (z. B. in Einstellungen): Versalien, gesperrt. */
val AbschnittStil: TextStyle = Basis.labelMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)

val ZeitkontoFormen = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Material 3 mit fester Palette „Graphit + Orange“, hell und dunkel. */
@Composable
fun ZeitkontoTheme(
    dunkel: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalZusatzFarben provides if (dunkel) ZusatzDunkel else ZusatzHell) {
        MaterialTheme(
            colorScheme = if (dunkel) DunklesSchema else HellesSchema,
            typography = ZeitkontoTypografie,
            shapes = ZeitkontoFormen,
            content = content,
        )
    }
}
