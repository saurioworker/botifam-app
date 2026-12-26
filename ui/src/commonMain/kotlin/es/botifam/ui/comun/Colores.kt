package es.botifam.ui.comun

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/*
 * Paleta del rediseño (D-126), medida en los diseños de Hoy (05-ui/figma): verde bosque, ámbar para los
 * avisos y rojo teja para las atrasadas. Las tarjetas usan surfaceContainerLowest (blanco en claro).
 * Ningún estado depende solo del color (D-112).
 */
internal val ColoresClaros = lightColorScheme(
    primary = Color(0xFF246653),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6F0E7),
    onPrimaryContainer = Color(0xFF183D35),
    secondary = Color(0xFF4E6359),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE6F0E7),
    onSecondaryContainer = Color(0xFF183D35),
    tertiary = Color(0xFF805515),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFAEED6),
    onTertiaryContainer = Color(0xFF5E3D0B),
    error = Color(0xFFA34738),
    onError = Color.White,
    errorContainer = Color(0xFFFBEBE6),
    onErrorContainer = Color(0xFF8A3426),
    background = Color(0xFFF6F9F6),
    onBackground = Color(0xFF183D35),
    surface = Color(0xFFF6F9F6),
    onSurface = Color(0xFF183D35),
    surfaceVariant = Color(0xFFE8EDE7),
    onSurfaceVariant = Color(0xFF596A62),
    outline = Color(0xFF75857B),
    outlineVariant = Color(0xFFDFE7E0),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF0F4F0),
    surfaceContainer = Color(0xFFE8EDE7),
    surfaceContainerHigh = Color(0xFFE2E8E2),
    surfaceContainerHighest = Color(0xFFDCE3DC),
)

internal val ColoresOscuros = darkColorScheme(
    primary = Color(0xFF8ED6B3),
    onPrimary = Color(0xFF0B2A1F),
    primaryContainer = Color(0xFF2A4438),
    onPrimaryContainer = Color(0xFFE5EEE8),
    secondary = Color(0xFFADBEB5),
    onSecondary = Color(0xFF1B2B24),
    secondaryContainer = Color(0xFF2A4438),
    onSecondaryContainer = Color(0xFFE5EEE8),
    tertiary = Color(0xFFF1CF88),
    onTertiary = Color(0xFF3C321D),
    tertiaryContainer = Color(0xFF3C321D),
    onTertiaryContainer = Color(0xFFF1CF88),
    error = Color(0xFFF4A493),
    onError = Color(0xFF442C28),
    errorContainer = Color(0xFF442C28),
    onErrorContainer = Color(0xFFF4A493),
    background = Color(0xFF111C18),
    onBackground = Color(0xFFE5EEE8),
    surface = Color(0xFF111C18),
    onSurface = Color(0xFFE5EEE8),
    surfaceVariant = Color(0xFF1B2B24),
    onSurfaceVariant = Color(0xFFADBEB5),
    outline = Color(0xFF7A9085),
    outlineVariant = Color(0xFF34483E),
    surfaceContainerLowest = Color(0xFF1C2B27),
    surfaceContainerLow = Color(0xFF16231F),
    surfaceContainer = Color(0xFF1B2B24),
    surfaceContainerHigh = Color(0xFF22332E),
    surfaceContainerHighest = Color(0xFF2B3A36),
)

/** Color de las tomas atrasadas (F006): el rojo teja del diseño; siempre acompañado de texto e icono (D-112). */
@Composable
fun colorAtrasada(): Color = MaterialTheme.colorScheme.error
