package com.nekoplay.app.ui.theme

import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import com.nekoplay.app.ui.components.LocalAeriMotionEnabled
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nekoplay.app.domain.NekoThemePreset

// Exact redesigned Nekoplay design tokens (Sakura Neko, Calico Cream, Midnight Cat, Matcha Mochi)
private val SakuraNekoScheme = darkColorScheme(
    primary = Color(0xFFFF6FA5),
    onPrimary = Color(0xFF3E001D),
    primaryContainer = Color(0xFF5C1436),
    onPrimaryContainer = Color(0xFFFFD9E5),
    secondary = Color(0xFFC7A6FF),
    onSecondary = Color(0xFF2C1259),
    secondaryContainer = Color(0xFF432874),
    onSecondaryContainer = Color(0xFFECDCFF),
    tertiary = Color(0xFF6EE7C8),
    onTertiary = Color(0xFF00382B),
    tertiaryContainer = Color(0xFF0B5140),
    onTertiaryContainer = Color(0xFFB8FFE9),
    background = Color(0xFF120E18),
    onBackground = Color(0xFFF2EBF8),
    surface = Color(0xFF16111D),
    onSurface = Color(0xFFF2EBF8),
    surfaceVariant = Color(0xFF231C2E),
    onSurfaceVariant = Color(0xFFC8BDD6),
    surfaceContainerLowest = Color(0xFF0E0B13),
    surfaceContainerLow = Color(0xFF1C1625),
    surfaceContainer = Color(0xFF231C2E),
    surfaceContainerHigh = Color(0xFF2C2438),
    surfaceContainerHighest = Color(0xFF362D44),
    outline = Color(0xFF8E81A0),
    outlineVariant = Color(0xFF3D334C),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF5A161A),
    onErrorContainer = Color(0xFFFFDAD6)
)

private val CalicoCreamScheme = lightColorScheme(
    primary = Color(0xFFD9467A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFD9E5),
    onPrimaryContainer = Color(0xFF3E001D),
    secondary = Color(0xFFC2783C),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE4CE),
    onSecondaryContainer = Color(0xFF361900),
    tertiary = Color(0xFF2A9D8F),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCFF7F1),
    onTertiaryContainer = Color(0xFF00382B),
    background = Color(0xFFFFF8F4),
    onBackground = Color(0xFF2B1E1A),
    surface = Color(0xFFFFF8F4),
    onSurface = Color(0xFF2B1E1A),
    surfaceVariant = Color(0xFFFFF0E8),
    onSurfaceVariant = Color(0xFF63504B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFF2EB),
    surfaceContainer = Color(0xFFFCE9E0),
    surfaceContainerHigh = Color(0xFFF5DFD5),
    surfaceContainerHighest = Color(0xFFEDD2C7),
    outline = Color(0xFF8F7A74),
    outlineVariant = Color(0xFFE5CEC4)
)

private val MidnightCatScheme = darkColorScheme(
    primary = Color(0xFFFF4E6B),
    onPrimary = Color(0xFF2B000A),
    primaryContainer = Color(0xFF5E1222),
    onPrimaryContainer = Color(0xFFFFD9DF),
    secondary = Color(0xFFA78BFA),
    onSecondary = Color(0xFF1D0D42),
    secondaryContainer = Color(0xFF2E2052),
    onSecondaryContainer = Color(0xFFE9DDFF),
    tertiary = Color(0xFF4FD1C5),
    onTertiary = Color(0xFF003731),
    tertiaryContainer = Color(0xFF0B4640),
    onTertiaryContainer = Color(0xFFB5FBF4),
    background = Color(0xFF060509),
    onBackground = Color(0xFFF3F0F8),
    surface = Color(0xFF0E0C14),
    onSurface = Color(0xFFF3F0F8),
    surfaceVariant = Color(0xFF181522),
    onSurfaceVariant = Color(0xFFB7AFC6),
    surfaceContainerLowest = Color(0xFF030205),
    surfaceContainerLow = Color(0xFF110F18),
    surfaceContainer = Color(0xFF171421),
    surfaceContainerHigh = Color(0xFF201C2D),
    surfaceContainerHighest = Color(0xFF2A253A),
    outline = Color(0xFF69607D),
    outlineVariant = Color(0xFF2C263B),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005)
)

private val MatchaMochiScheme = darkColorScheme(
    primary = Color(0xFF7EE09B),
    onPrimary = Color(0xFF072512),
    primaryContainer = Color(0xFF1E4C2E),
    onPrimaryContainer = Color(0xFFC8F9D5),
    secondary = Color(0xFFF5D59C),
    onSecondary = Color(0xFF2B1E05),
    secondaryContainer = Color(0xFF4A3A1E),
    onSecondaryContainer = Color(0xFFFFECC9),
    tertiary = Color(0xFFFF8FAB),
    onTertiary = Color(0xFF3E001A),
    tertiaryContainer = Color(0xFF5C1A33),
    onTertiaryContainer = Color(0xFFFFD9E3),
    background = Color(0xFF0E1511),
    onBackground = Color(0xFFE8F3EC),
    surface = Color(0xFF141E18),
    onSurface = Color(0xFFE8F3EC),
    surfaceVariant = Color(0xFF1F2E25),
    onSurfaceVariant = Color(0xFFACC2B4),
    surfaceContainerLowest = Color(0xFF090E0B),
    surfaceContainerLow = Color(0xFF16221B),
    surfaceContainer = Color(0xFF1D2C23),
    surfaceContainerHigh = Color(0xFF25372C),
    surfaceContainerHighest = Color(0xFF2E4437),
    outline = Color(0xFF6D8576),
    outlineVariant = Color(0xFF2E4236),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005)
)

/**
 * Material 3 Expressive spatial spring specs tuned for silky-smooth 90Hz–165Hz+ frame pacing.
 */
object NekoExpressiveMotion {
    fun <T> fastSpatial(): SpringSpec<T> = spring(
        dampingRatio = 0.65f,
        stiffness = 750f
    )

    fun <T> defaultSpatial(): SpringSpec<T> = spring(
        dampingRatio = 0.72f,
        stiffness = 420f
    )

    fun morphCornerSpec(): SpringSpec<Dp> = spring(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMediumLow
    )
}

private val NekoExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

val NekoMonoStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Medium,
    fontSize = 12.sp,
    lineHeight = 14.sp,
    letterSpacing = 0.sp
)

private val NekoplayTypography = Typography(
    displaySmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.25).sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 19.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.1.sp),
    bodySmall = TextStyle(fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.15.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 14.sp, letterSpacing = 0.25.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.2.sp)
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NekoplayTheme(
    preset: NekoThemePreset = NekoThemePreset.SAKURA_NEKO,
    dynamicColor: Boolean = false,
    expressiveMotion: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (preset.isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        preset == NekoThemePreset.SAKURA_NEKO -> SakuraNekoScheme
        preset == NekoThemePreset.CALICO_CREAM -> CalicoCreamScheme
        preset == NekoThemePreset.MIDNIGHT_CAT -> MidnightCatScheme
        else -> MatchaMochiScheme
    }

    CompositionLocalProvider(LocalAeriMotionEnabled provides expressiveMotion) {
        MaterialTheme(
            colorScheme = colorScheme,
            motionScheme = if (expressiveMotion) MotionScheme.expressive() else MotionScheme.standard(),
            shapes = NekoExpressiveShapes,
            typography = NekoplayTypography,
            content = content
        )
    }
}
