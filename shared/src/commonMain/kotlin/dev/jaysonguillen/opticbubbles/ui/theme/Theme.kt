package dev.jaysonguillen.opticbubbles.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Colours with meaning that Material's scheme has no slot for: right, wrong and in-between answers. */
@Immutable
class StatusColors(
    val good: Color, val onGood: Color, val goodContainer: Color, val onGoodContainer: Color,
    val warn: Color, val onWarn: Color, val warnContainer: Color, val onWarnContainer: Color,
)

private val LightStatus = StatusColors(
    good = Color(0xFF1B8A4B), onGood = Color.White, goodContainer = Color(0xFFD5F5E1), onGoodContainer = Color(0xFF053B1E),
    warn = Color(0xFFB86E00), onWarn = Color.White, warnContainer = Color(0xFFFFE8C2), onWarnContainer = Color(0xFF4A2B00),
)
private val DarkStatus = StatusColors(
    good = Color(0xFF6FDC9B), onGood = Color(0xFF00391A), goodContainer = Color(0xFF0B5230), onGoodContainer = Color(0xFFD5F5E1),
    warn = Color(0xFFFFB955), onWarn = Color(0xFF452800), warnContainer = Color(0xFF633C00), onWarnContainer = Color(0xFFFFE8C2),
)

/** The brand gradient used by headers, the main button and avatars. */
val BrandGradient = androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF4F36E8), Color(0xFF8B3CF0), Color(0xFFC04BDB)))

/** The Board exams area's own look: deep teal into indigo, so it reads as a separate module from the classroom side. */
val BoardGradient = androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF0B6E6B), Color(0xFF1D5FD1), Color(0xFF4338CA)))

/** One colour per part of a board exam, used the same way everywhere a part is shown. */
val BoardPartColors = listOf(
    Color(0xFF4F46E5), Color(0xFF0D9488), Color(0xFFF59E0B), Color(0xFFE11D48),
    Color(0xFF0284C7), Color(0xFF7C3AED), Color(0xFF65A30D), Color(0xFFEA580C),
)

val LocalStatusColors = staticCompositionLocalOf { LightStatus }

val MaterialTheme.status: StatusColors
    @Composable @ReadOnlyComposable get() = LocalStatusColors.current

private val Light = lightColorScheme(
    primary = Color(0xFF5B3DF5), onPrimary = Color.White,
    primaryContainer = Color(0xFFE6E0FF), onPrimaryContainer = Color(0xFF1D0A78),
    secondary = Color(0xFF0B8F7E), onSecondary = Color.White,
    secondaryContainer = Color(0xFFCDF2EA), onSecondaryContainer = Color(0xFF00362E),
    tertiary = Color(0xFFE07B00), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE5C2), onTertiaryContainer = Color(0xFF462600),
    error = Color(0xFFD13438), onError = Color.White,
    errorContainer = Color(0xFFFFDAD8), onErrorContainer = Color(0xFF4B0A0C),
    background = Color(0xFFF6F5FB), onBackground = Color(0xFF16132B),
    surface = Color(0xFFF6F5FB), onSurface = Color(0xFF16132B),
    surfaceVariant = Color(0xFFE7E4F4), onSurfaceVariant = Color(0xFF55506F),
    outline = Color(0xFF858AA6), outlineVariant = Color(0xFFDDD9EE),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFEFEDFA), surfaceContainerHigh = Color(0xFFE9E6F6), surfaceContainerHighest = Color(0xFFE2DFF2),
    inverseSurface = Color(0xFF2A2E45), inverseOnSurface = Color(0xFFF0F1FB), inversePrimary = Color(0xFFB7C3FF),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFC8BCFF), onPrimary = Color(0xFF2A0F9E),
    primaryContainer = Color(0xFF4326C9), onPrimaryContainer = Color(0xFFE6E0FF),
    secondary = Color(0xFF5FD9C4), onSecondary = Color(0xFF00382F),
    secondaryContainer = Color(0xFF00524A), onSecondaryContainer = Color(0xFFCDF2EA),
    tertiary = Color(0xFFFFB866), onTertiary = Color(0xFF4A2800),
    tertiaryContainer = Color(0xFF693C00), onTertiaryContainer = Color(0xFFFFE5C2),
    error = Color(0xFFFFB3B0), onError = Color(0xFF5E1015),
    errorContainer = Color(0xFF8B1E24), onErrorContainer = Color(0xFFFFDAD8),
    background = Color(0xFF100E1B), onBackground = Color(0xFFE4E5F4),
    surface = Color(0xFF100E1B), onSurface = Color(0xFFE4E5F4),
    surfaceVariant = Color(0xFF2A2E44), onSurfaceVariant = Color(0xFFBFC3DD),
    outline = Color(0xFF8A8EA8), outlineVariant = Color(0xFF383C55),
    surfaceContainerLowest = Color(0xFF1A1D2D), surfaceContainerLow = Color(0xFF1A1D2D),
    surfaceContainer = Color(0xFF1B1E2E), surfaceContainerHigh = Color(0xFF242839), surfaceContainerHighest = Color(0xFF2E3245),
    inverseSurface = Color(0xFFE4E5F4), inverseOnSurface = Color(0xFF2A2E45), inversePrimary = Color(0xFF3050E0),
)

private val OpticShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

private val base = Typography()
private val OpticTypography = Typography(
    displayMedium = base.displayMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-1).sp),
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.4.sp),
)

@Composable
fun OpticTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalStatusColors provides if (dark) DarkStatus else LightStatus) {
        MaterialTheme(
            colorScheme = if (dark) Dark else Light,
            shapes = OpticShapes,
            typography = OpticTypography,
            content = content,
        )
    }
}
