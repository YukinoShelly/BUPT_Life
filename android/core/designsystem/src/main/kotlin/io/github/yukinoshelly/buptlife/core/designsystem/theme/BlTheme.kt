package io.github.yukinoshelly.buptlife.core.designsystem.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.yukinoshelly.buptlife.core.model.ThemeMode

// Authentic BUPT Life v1.x Warm Cream Paper + Terracotta + Sage + Espresso Dark Card Palette
private val LightColors = lightColorScheme(
    primary = Color(0xFFD86645),              // Original accent / primary terracotta
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFF7E2D9),     // Original accent_soft
    onPrimaryContainer = Color(0xFF4A190A),
    secondary = Color(0xFF3F7F60),            // Original income / sage green
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE3F0E8),   // Original income_soft
    onSecondaryContainer = Color(0xFF103524),
    tertiary = Color(0xFF8C6239),             // Warm caramel-umber for sport/training
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF3E4D3),
    onTertiaryContainer = Color(0xFF36210C),
    error = Color(0xFFC0392B),                // Original danger
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFCE0DC),
    onErrorContainer = Color(0xFF54110A),
    background = Color(0xFFF6F2EB),           // Original cream / bg
    onBackground = Color(0xFF201E1A),         // Original ink / text
    surface = Color(0xFFF6F2EB),              // Original cream
    onSurface = Color(0xFF201E1A),            // Original ink
    surfaceVariant = Color(0xFFEFE8DC),       // Original soft
    onSurfaceVariant = Color(0xFF6B645A),     // Warm readable muted ink
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAF6EE),
    surfaceContainer = Color(0xFFFFFDF8),     // Original paper / card
    surfaceContainerHigh = Color(0xFFEFE8DC), // Original soft
    surfaceContainerHighest = Color(0xFFE5DDD0),
    outline = Color(0xFF8B8479),              // Original muted
    outlineVariant = Color(0xFFEAE3D8),       // Original line
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFF2997B),              // Warm terracotta light
    onPrimary = Color(0xFF4A190A),
    primaryContainer = Color(0xFF6E2E1A),
    onPrimaryContainer = Color(0xFFFDE4DB),
    secondary = Color(0xFF7BC49E),            // Soft sage light
    onSecondary = Color(0xFF0A3320),
    secondaryContainer = Color(0xFF214E39),
    onSecondaryContainer = Color(0xFFD6F2E2),
    tertiary = Color(0xFFDAB48A),
    onTertiary = Color(0xFF3A230D),
    tertiaryContainer = Color(0xFF54391D),
    onTertiaryContainer = Color(0xFFF7E5D0),
    error = Color(0xFFF2948A),
    onError = Color(0xFF5A120B),
    errorContainer = Color(0xFF7E2118),
    onErrorContainer = Color(0xFFFCE0DC),
    background = Color(0xFF171512),           // Warm espresso night
    onBackground = Color(0xFFF1ECE3),
    surface = Color(0xFF171512),
    onSurface = Color(0xFFF1ECE3),
    surfaceVariant = Color(0xFF2E2A24),
    onSurfaceVariant = Color(0xFFB5ACA0),
    surfaceContainerLowest = Color(0xFF12100E),
    surfaceContainerLow = Color(0xFF1E1B17),
    surfaceContainer = Color(0xFF26231E),     // Original dark_card
    surfaceContainerHigh = Color(0xFF312D26),
    surfaceContainerHighest = Color(0xFF3C372F),
    outline = Color(0xFF8B8479),
    outlineVariant = Color(0xFF3B352D),
)

@Immutable
data class ExtendedColors(
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val heroCard: Color,
    val onHeroCard: Color,
    val onHeroCardMuted: Color,
    val heroAccent: Color,
)

private val LightExtendedColors = ExtendedColors(
    warning = Color(0xFFB94E31),              // Original accent_dark
    onWarning = Color(0xFFFFFFFF),
    warningContainer = Color(0xFFF7E2D9),     // Original accent_soft
    onWarningContainer = Color(0xFF4F1D0E),
    success = Color(0xFF3F7F60),              // Original income
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFE3F0E8),     // Original income_soft
    onSuccessContainer = Color(0xFF123B27),
    heroCard = Color(0xFF26231E),             // Signature original dark_card
    onHeroCard = Color(0xFFFFFDF8),
    onHeroCardMuted = Color(0xFFC8BFB2),
    heroAccent = Color(0xFFD86645),
)

private val DarkExtendedColors = ExtendedColors(
    warning = Color(0xFFF2A46B),
    onWarning = Color(0xFF472100),
    warningContainer = Color(0xFF5D3418),
    onWarningContainer = Color(0xFFFCE4D2),
    success = Color(0xFF7BC49E),
    onSuccess = Color(0xFF0A3320),
    successContainer = Color(0xFF214E39),
    onSuccessContainer = Color(0xFFD6F2E2),
    heroCard = Color(0xFF2E2922),
    onHeroCard = Color(0xFFF6F2EB),
    onHeroCardMuted = Color(0xFFB5ACA0),
    heroAccent = Color(0xFFF2997B),
)

@Immutable
data class CourseColorPair(
    val container: Color,
    val content: Color,
)

// Warm stationery pastel course palette (matching original TimetableApp + daily-ledger aesthetic, WCAG AA >= 4.5:1)
object CoursePalette {
    val light: List<CourseColorPair> = listOf(
        CourseColorPair(Color(0xFFF7E2D9), Color(0xFF5A2110)), // Terracotta blush
        CourseColorPair(Color(0xFFE3F0E8), Color(0xFF15422B)), // Sage leaf
        CourseColorPair(Color(0xFFF3E9D2), Color(0xFF4D380E)), // Warm sand
        CourseColorPair(Color(0xFFF9E2E6), Color(0xFF5D1D29)), // Dusty rose
        CourseColorPair(Color(0xFFE1EEF2), Color(0xFF163D49)), // Misty celadon
        CourseColorPair(Color(0xFFE9E6F3), Color(0xFF2F2552)), // Soft wisteria
        CourseColorPair(Color(0xFFF8E7D2), Color(0xFF57300D)), // Apricot cream
        CourseColorPair(Color(0xFFE6EFE0), Color(0xFF244016)), // Matcha mist
        CourseColorPair(Color(0xFFE6E9F0), Color(0xFF232C3D)), // Slate ink wash
        CourseColorPair(Color(0xFFF3E2DA), Color(0xFF4F2717)), // Clay peach
        CourseColorPair(Color(0xFFE2EFEF), Color(0xFF134040)), // Teal paper
        CourseColorPair(Color(0xFFF2E4EF), Color(0xFF4F1D45)), // Plum blossom
    )

    val dark: List<CourseColorPair> = listOf(
        CourseColorPair(Color(0xFF522A1E), Color(0xFFFCE2D8)),
        CourseColorPair(Color(0xFF1E402E), Color(0xFFD7F0E1)),
        CourseColorPair(Color(0xFF483A1B), Color(0xFFF7EAC8)),
        CourseColorPair(Color(0xFF52232D), Color(0xFFFCDDE3)),
        CourseColorPair(Color(0xFF1E3C47), Color(0xFFD6EEF5)),
        CourseColorPair(Color(0xFF342B4F), Color(0xFFE7E0FA)),
        CourseColorPair(Color(0xFF4F3119), Color(0xFFFCE4CC)),
        CourseColorPair(Color(0xFF2B3F1E), Color(0xFFE1F0D6)),
        CourseColorPair(Color(0xFF2B313D), Color(0xFFE0E5F0)),
        CourseColorPair(Color(0xFF4A2C21), Color(0xFFF5DFD6)),
        CourseColorPair(Color(0xFF1B3F3F), Color(0xFFD2F0F0)),
        CourseColorPair(Color(0xFF4A2542), Color(0xFFF5DCF0)),
    )

    fun indexForName(courseName: String): Int =
        Math.floorMod(courseName.trim().hashCode(), light.size)

    fun pairFor(courseName: String, overrideIndex: Int?, darkTheme: Boolean): CourseColorPair {
        val list = if (darkTheme) dark else light
        val idx = overrideIndex?.let { Math.floorMod(it, list.size) } ?: indexForName(courseName)
        return list[idx]
    }
}

@Immutable
data class BlSpacing(
    val xxs: Dp = 2.dp,
    val xs: Dp = 4.dp,
    val s: Dp = 8.dp,
    val m: Dp = 12.dp,
    val l: Dp = 16.dp,
    val xl: Dp = 24.dp,
    val xxl: Dp = 32.dp,
)

private val BlShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
)

private val BlTypography = Typography(
    displaySmall = TextStyle(fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)

val LocalExtendedColors = staticCompositionLocalOf { LightExtendedColors }
val LocalBlSpacing = staticCompositionLocalOf { BlSpacing() }
val LocalIsDarkTheme = staticCompositionLocalOf { false }

object BlThemeTokens {
    val extendedColors: ExtendedColors
        @Composable get() = LocalExtendedColors.current
    val spacing: BlSpacing
        @Composable get() = LocalBlSpacing.current
    val isDark: Boolean
        @Composable get() = LocalIsDarkTheme.current
}

@Composable
fun BlTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val ctx = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }
    val extended = if (darkTheme) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(
        LocalExtendedColors provides extended,
        LocalBlSpacing provides BlSpacing(),
        LocalIsDarkTheme provides darkTheme,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = BlTypography,
            shapes = BlShapes,
            content = content,
        )
    }
}
