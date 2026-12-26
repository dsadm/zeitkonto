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
 * Farbwelt „Hellblau“: kühles Blau als einziger Akzent auf hellem, leicht bläulichem Grund.
 * Feste Palette (kein Dynamic Color), damit App, Widget und Logo zusammenpassen.
 * Kontraste (WCAG AA): Haupttext (onSurface) auf Flächen ≥ 7:1, Nebentext und Akzent ≥ 4.5:1.
 * Dialoge liegen auf surfaceContainerHigh – dort müssen Textknöpfe (primary ≥ 4.5:1) und
 * Feldrahmen (outline ≥ 3:1) noch lesbar sein, deshalb ist die Stufe hell so hell wie surfaceContainer.
 * Plus/Minus bleiben grün/rot (ZusatzFarben), Tertiär (grün) für Gleittage.
 */

private val BlauHell = Color(0xFF1E6FBF)
private val BlauDunkel = Color(0xFF8CC4FF)
/** Akzent auf der hellen Snackbar im Dunkelmodus: [BlauHell] erreicht dort nur 4,17:1. */
private val BlauAufHell = Color(0xFF175CA3)

val HellesSchema: ColorScheme = lightColorScheme(
    primary = BlauHell,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD9ECFB),
    onPrimaryContainer = Color(0xFF0B2A4A),
    secondary = Color(0xFF4F6073),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDDE5EE),
    onSecondaryContainer = Color(0xFF142233),
    tertiary = Color(0xFF3F6B5A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD5EADF),
    onTertiaryContainer = Color(0xFF0C2018),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    background = Color(0xFFF4F8FC),
    onBackground = Color(0xFF12263F),
    surface = Color(0xFFF4F8FC),
    onSurface = Color(0xFF12263F),
    surfaceVariant = Color(0xFFDFE6EE),
    onSurfaceVariant = Color(0xFF4E5D6E),
    surfaceTint = Color(0xFF4F6073),
    surfaceBright = Color(0xFFF4F8FC),
    surfaceDim = Color(0xFFD6DDE6),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEEF3F9),
    surfaceContainer = Color(0xFFEBF1F7),
    surfaceContainerHigh = Color(0xFFEBF1F7),
    surfaceContainerHighest = Color(0xFFDCE4ED),
    outline = Color(0xFF7D8A99),
    outlineVariant = Color(0xFFCDD6E1),
    inverseSurface = Color(0xFF27313D),
    inverseOnSurface = Color(0xFFEEF3F9),
    inversePrimary = BlauDunkel,
    scrim = Color(0xFF000000),
)

val DunklesSchema: ColorScheme = darkColorScheme(
    primary = BlauDunkel,
    onPrimary = Color(0xFF00315C),
    primaryContainer = Color(0xFF0F4A80),
    onPrimaryContainer = Color(0xFFD6E9FF),
    secondary = Color(0xFFB8C6D6),
    onSecondary = Color(0xFF22313F),
    secondaryContainer = Color(0xFF34404E),
    onSecondaryContainer = Color(0xFFD9E3EE),
    tertiary = Color(0xFF9DD1BA),
    onTertiary = Color(0xFF0E3326),
    tertiaryContainer = Color(0xFF26493B),
    onTertiaryContainer = Color(0xFFD5EADF),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
    background = Color(0xFF0F141A),
    onBackground = Color(0xFFE2E8EF),
    surface = Color(0xFF0F141A),
    onSurface = Color(0xFFE2E8EF),
    surfaceVariant = Color(0xFF2A333E),
    onSurfaceVariant = Color(0xFFB3BEC9),
    surfaceTint = Color(0xFFB8C6D6),
    surfaceBright = Color(0xFF353D47),
    surfaceDim = Color(0xFF0F141A),
    surfaceContainerLowest = Color(0xFF0A0E13),
    surfaceContainerLow = Color(0xFF161C23),
    surfaceContainer = Color(0xFF1A2028),
    surfaceContainerHigh = Color(0xFF242B33),
    surfaceContainerHighest = Color(0xFF2E353E),
    outline = Color(0xFF86919D),
    outlineVariant = Color(0xFF3C4651),
    inverseSurface = Color(0xFFE2E8EF),
    inverseOnSurface = Color(0xFF27313D),
    inversePrimary = BlauAufHell,
    scrim = Color(0xFF000000),
)

/**
 * Zusätzliche Farben außerhalb des Material-Schemas: Plus/Minus beim Saldo (dezent, nicht
 * signalrot/-grün) und ruhige Inhaltsflächen (hell: weiß auf Off-White, dunkel: etwas heller als der Grund).
 */
@Immutable
data class ZusatzFarben(
    val positiv: Color,
    val negativ: Color,
    val flaeche: Color,
    val flaecheRand: Color,
    /** Feiertage im Kalender: warmer Ton, damit sie sich von allen Abwesenheitsarten abheben. */
    val feiertag: Color,
    val aufFeiertag: Color,
    /** Tage der Nachbarmonate im Kalender: zurückgenommen, aber mit mindestens 4,5:1 Kontrast. */
    val nebenmonat: Color,
)

internal val ZusatzHell = ZusatzFarben(
    positiv = Color(0xFF2F6B4F),
    negativ = Color(0xFFA8322A),
    flaeche = Color(0xFFFFFFFF),
    flaecheRand = Color(0xFFDFE6EE),
    feiertag = Color(0xFFF6E6C4),
    aufFeiertag = Color(0xFF3A2C05),
    nebenmonat = Color(0xFF627184),
)
internal val ZusatzDunkel = ZusatzFarben(
    positiv = Color(0xFF8FCFAE),
    negativ = Color(0xFFF0A49C),
    flaeche = Color(0xFF18202A),
    flaecheRand = Color(0xFF28323D),
    feiertag = Color(0xFF4D3F17),
    aufFeiertag = Color(0xFFF6E6C4),
    nebenmonat = Color(0xFF86919D),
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

/** Material 3 mit fester Palette „Hellblau“, hell und dunkel. */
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
