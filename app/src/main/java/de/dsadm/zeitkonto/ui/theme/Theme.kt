package de.dsadm.zeitkonto.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val Hell = lightColorScheme(
    primary = Color(0xFF1F5F8B),
    secondary = Color(0xFF4E6070),
    tertiary = Color(0xFF6A5A7D),
)

private val Dunkel = darkColorScheme(
    primary = Color(0xFF9CCBF2),
    secondary = Color(0xFFB6C9DA),
    tertiary = Color(0xFFD4BFE8),
)

/** Material 3 mit Dynamic Color (ab Android 12) und Dark Mode. */
@Composable
fun ZeitkontoTheme(
    dunkel: Boolean = isSystemInDarkTheme(),
    dynamischeFarben: Boolean = true,
    content: @Composable () -> Unit,
) {
    val farben = when {
        dynamischeFarben && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (dunkel) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        dunkel -> Dunkel
        else -> Hell
    }
    MaterialTheme(colorScheme = farben, content = content)
}
