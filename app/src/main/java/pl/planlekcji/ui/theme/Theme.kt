package pl.planlekcji.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import pl.planlekcji.notify.AppTheme

/** Czy aktywny jest motyw AMOLED (czarne tło, kolor przedmiotów tylko w akcentach). */
val LocalAmoled = staticCompositionLocalOf { false }

/** Czy ekran jest ciemny — według wybranego motywu, nie tylko ustawienia telefonu. */
val LocalDarkTheme = staticCompositionLocalOf { false }

@Composable
fun isAppInDarkTheme(theme: AppTheme): Boolean = theme == AppTheme.AMOLED || isSystemInDarkTheme()

@Composable
fun PlanLekcjiTheme(
    theme: AppTheme = AppTheme.SYSTEM,
    content: @Composable () -> Unit,
) {
    val dark = isAppInDarkTheme(theme)
    val context = LocalContext.current
    val colors = when (theme) {
        AppTheme.AMOLED -> AmoledColors
        AppTheme.NAVY_CORAL -> if (dark) NavyCoralDark else NavyCoralLight
        AppTheme.SYSTEM -> when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            dark -> darkColorScheme()
            else -> lightColorScheme()
        }
    }
    CompositionLocalProvider(
        LocalAmoled provides (theme == AppTheme.AMOLED),
        LocalDarkTheme provides dark,
    ) {
        MaterialTheme(colorScheme = colors, content = content)
    }
}

// Granat i koral: granatowe nagłówki i zaznaczenia, koralowy akcent, chłodne jasne tło.
private val Navy = Color(0xFF1F2A5C)
private val NavyLight = Color(0xFFAAB4F0)
private val Coral = Color(0xFFE8654A)
private val CoralLight = Color(0xFFF0997B)

private val NavyCoralLight: ColorScheme = lightColorScheme(
    primary = Navy,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE1FA),
    onPrimaryContainer = Color(0xFF121838),
    secondary = Coral,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFCE3DC),
    onSecondaryContainer = Color(0xFF4A1B0C),
    tertiary = Coral,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFCE3DC),
    onTertiaryContainer = Color(0xFF4A1B0C),
    background = Color(0xFFF6F6FB),
    onBackground = Color(0xFF14172B),
    surface = Color(0xFFF6F6FB),
    onSurface = Color(0xFF14172B),
    onSurfaceVariant = Color(0xFF5B5F7A),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF0F1F8),
    surfaceContainer = Color(0xFFEBECF5),
    surfaceContainerHigh = Color(0xFFE5E6F1),
    surfaceContainerHighest = Color(0xFFDFE0EC),
    outline = Color(0xFF8A8DA6),
    outlineVariant = Color(0xFFDCDDEA),
)

private val NavyCoralDark: ColorScheme = darkColorScheme(
    primary = NavyLight,
    onPrimary = Color(0xFF121838),
    primaryContainer = Color(0xFF2E3A7A),
    onPrimaryContainer = Color(0xFFDDE1FA),
    secondary = CoralLight,
    onSecondary = Color(0xFF4A1B0C),
    secondaryContainer = Color(0xFF5C2A1C),
    onSecondaryContainer = Color(0xFFFCE3DC),
    tertiary = CoralLight,
    onTertiary = Color(0xFF4A1B0C),
    tertiaryContainer = Color(0xFF5C2A1C),
    onTertiaryContainer = Color(0xFFFCE3DC),
    background = Color(0xFF12141E),
    onBackground = Color(0xFFE6E7F0),
    surface = Color(0xFF12141E),
    onSurface = Color(0xFFE6E7F0),
    onSurfaceVariant = Color(0xFFA9ACC2),
    surfaceContainerLowest = Color(0xFF0D0F17),
    surfaceContainerLow = Color(0xFF181B27),
    surfaceContainer = Color(0xFF1C1F2C),
    surfaceContainerHigh = Color(0xFF232737),
    surfaceContainerHighest = Color(0xFF2B2F41),
    outline = Color(0xFF767A93),
    outlineVariant = Color(0xFF34384B),
)

// AMOLED: czysta czerń (piksele wyłączone), powierzchnie ledwo jaśniejsze, akcenty granat i koral.
private val AmoledColors: ColorScheme = darkColorScheme(
    primary = NavyLight,
    onPrimary = Color(0xFF121838),
    primaryContainer = Color(0xFF1F2A5C),
    onPrimaryContainer = Color(0xFFDDE1FA),
    secondary = CoralLight,
    onSecondary = Color(0xFF4A1B0C),
    secondaryContainer = Color(0xFF1A1B20),
    onSecondaryContainer = Color(0xFFF5C4B3),
    tertiary = CoralLight,
    onTertiary = Color(0xFF4A1B0C),
    tertiaryContainer = Color(0xFF1A1B20),
    onTertiaryContainer = Color(0xFFF5C4B3),
    background = Color.Black,
    onBackground = Color(0xFFECECF2),
    surface = Color.Black,
    onSurface = Color(0xFFECECF2),
    onSurfaceVariant = Color(0xFF9A9CA8),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0A0A0C),
    surfaceContainer = Color(0xFF0E0E11),
    surfaceContainerHigh = Color(0xFF141418),
    surfaceContainerHighest = Color(0xFF1B1B20),
    outline = Color(0xFF5C5E69),
    outlineVariant = Color(0xFF1C1D22),
)
