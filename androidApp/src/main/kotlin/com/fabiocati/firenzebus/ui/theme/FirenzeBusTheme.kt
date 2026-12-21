package com.fabiocati.firenzebus.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.fabiocati.firenzebus.shared.domain.model.AppThemeMode

@Immutable
data class FirenzeSemanticColors(
    val isDark: Boolean,
    val cobalt: Color,
    val cobaltContainer: Color,
    val onCobaltContainer: Color,
    val petrol: Color,
    val petrolBg: Color,
    val petrolFg: Color,
    val onTimeFg: Color,
    val onTimeBg: Color,
    val onTimeDot: Color,
    val warnFg: Color,
    val warnBg: Color,
    val warnDot: Color,
    val lateFg: Color,
    val lateBg: Color,
    val lateDot: Color,
    val ink: Color,
    val inkSecondary: Color,
    val inkTertiary: Color,
    val favoriteStar: Color,
    // Haze frosted tiers (CupertinoMaterials)
    val hazeUltraThin: Color,
    val hazeThin: Color,
    val hazeRegular: Color,
    val hazeThick: Color,
    val hazeCard: Color,
    val hazeCardHover: Color,
    val hazeCobaltContainer: Color,
    val hazeInverse: Color,
    val hazeInverseInk: Color,
    val hazeEdge: Color,
    val hazeEdgeSoft: Color,
    // Editorial vector Florence map colors
    val mapBg: Color,
    val mapBlock: Color,
    val mapPark: Color,
    val mapParkDeep: Color,
    val mapRiver: Color,
    val mapRiverDeep: Color,
    val mapRiverEdge: Color,
    val mapStreetMinor: Color,
    val mapStreetMajor: Color,
    val mapStreetViale: Color,
    val mapStreetCasing: Color,
    val mapBridge: Color,
    val mapDuomo: Color,
    val mapMonument: Color,
    val mapLabel: Color,
    val mapStopBg: Color,
    val mapRouteCasing: Color,
)

enum class HazeTier(val blurRadius: Dp) {
    ULTRA_THIN(20.dp),
    THIN(24.dp),
    REGULAR(28.dp),
    THICK(32.dp),
    INVERSE(32.dp),
}

val LightFirenzeSemanticColors = FirenzeSemanticColors(
    isDark = false,
    cobalt = Color(0xFF0B57D0),
    cobaltContainer = Color(0xFFD3E3FD),
    onCobaltContainer = Color(0xFF041E49),
    petrol = Color(0xFF006A6A),
    petrolBg = Color(0xFFDFF4F3),
    petrolFg = Color(0xFF005050),
    onTimeFg = Color(0xFF146C2E),
    onTimeBg = Color(0xFFE0F5E6),
    onTimeDot = Color(0xFF1A8A3B),
    warnFg = Color(0xFF8C4F00),
    warnBg = Color(0xFFFEEFD1),
    warnDot = Color(0xFFC97200),
    lateFg = Color(0xFFB3261E),
    lateBg = Color(0xFFFCE5E3),
    lateDot = Color(0xFFC5221F),
    ink = Color(0xFF171A1F),
    inkSecondary = Color(0xFF444B55),
    inkTertiary = Color(0xFF646C77),
    favoriteStar = Color(0xFFD97706),
    hazeUltraThin = Color(0x80F8F9FB),      // rgba(248,249,251,0.50)
    hazeThin = Color(0xADF8F9FB),           // rgba(248,249,251,0.68)
    hazeRegular = Color(0xC7F5F6F9),        // rgba(245,246,249,0.78)
    hazeThick = Color(0xE0F3F5F9),          // rgba(243,245,249,0.88)
    hazeCard = Color(0xCCFFFFFF),           // rgba(255,255,255,0.80)
    hazeCardHover = Color(0xE6FFFFFF),
    hazeCobaltContainer = Color(0xE0D3E3FD),
    hazeInverse = Color(0xE022262E),
    hazeInverseInk = Color(0xFFF1F3F6),
    hazeEdge = Color(0x1A111827),
    hazeEdgeSoft = Color(0x8CFFFFFF),
    mapBg = Color(0xFFEFEFE9),
    mapBlock = Color(0xFFE4E3DC),
    mapPark = Color(0xFFD4E8D2),
    mapParkDeep = Color(0xFFC4DEC1),
    mapRiver = Color(0xFFA8D4F0),
    mapRiverDeep = Color(0xFF91C6E8),
    mapRiverEdge = Color(0xFF7CB5DB),
    mapStreetMinor = Color(0xFFE2E1D8),
    mapStreetMajor = Color(0xFFFFFFFF),
    mapStreetViale = Color(0xFFFDFCF7),
    mapStreetCasing = Color(0xFFD2D0C5),
    mapBridge = Color(0xFFFBFAF5),
    mapDuomo = Color(0xFFD47A57),
    mapMonument = Color(0xFFD5CFC3),
    mapLabel = Color(0xFF62686E),
    mapStopBg = Color(0xFFFFFFFF),
    mapRouteCasing = Color(0xEBFFFFFF),
)

val DarkFirenzeSemanticColors = FirenzeSemanticColors(
    isDark = true,
    cobalt = Color(0xFFA8C7FA),
    cobaltContainer = Color(0xFF0842A0),
    onCobaltContainer = Color(0xFFD3E3FD),
    petrol = Color(0xFF4FD8DB),
    petrolBg = Color(0xFF0B3436),
    petrolFg = Color(0xFF7DE8EA),
    onTimeFg = Color(0xFF7BE298),
    onTimeBg = Color(0xFF0F301A),
    onTimeDot = Color(0xFF38C166),
    warnFg = Color(0xFFFFCA78),
    warnBg = Color(0xFF3D2405),
    warnDot = Color(0xFFF29D38),
    lateFg = Color(0xFFFFAAA5),
    lateBg = Color(0xFF451414),
    lateDot = Color(0xFFEF5350),
    ink = Color(0xFFE8ECF2),
    inkSecondary = Color(0xFFB9C1CE),
    inkTertiary = Color(0xFF8A94A4),
    favoriteStar = Color(0xFFFBBF24),
    hazeUltraThin = Color(0x941C1E24),      // rgba(28,30,36,0.58)
    hazeThin = Color(0xB8181A20),           // rgba(24,26,32,0.72)
    hazeRegular = Color(0xD114161C),        // rgba(20,22,28,0.82)
    hazeThick = Color(0xE612141A),          // rgba(18,20,26,0.90)
    hazeCard = Color(0xBD222630),           // rgba(34,38,48,0.74)
    hazeCardHover = Color(0xD92C323E),
    hazeCobaltContainer = Color(0xDB0842A0),
    hazeInverse = Color(0xE6E8ECF2),
    hazeInverseInk = Color(0xFF171A1F),
    hazeEdge = Color(0x1FFFFFFF),
    hazeEdgeSoft = Color(0x26FFFFFF),
    mapBg = Color(0xFF13171F),
    mapBlock = Color(0xFF191F2A),
    mapPark = Color(0xFF142621),
    mapParkDeep = Color(0xFF11211C),
    mapRiver = Color(0xFF122D4A),
    mapRiverDeep = Color(0xFF0E243C),
    mapRiverEdge = Color(0xFF1E4672),
    mapStreetMinor = Color(0xFF1D2431),
    mapStreetMajor = Color(0xFF262F40),
    mapStreetViale = Color(0xFF2C3649),
    mapStreetCasing = Color(0xFF0D1016),
    mapBridge = Color(0xFF333F54),
    mapDuomo = Color(0xFF944D35),
    mapMonument = Color(0xFF28303E),
    mapLabel = Color(0xFF7A8599),
    mapStopBg = Color(0xFF151A24),
    mapRouteCasing = Color(0xEB13171F),
)

private val LightM3ColorScheme = lightColorScheme(
    primary = Color(0xFF0B57D0),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD3E3FD),
    onPrimaryContainer = Color(0xFF041E49),
    secondary = Color(0xFF006A6A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDFF4F3),
    onSecondaryContainer = Color(0xFF005050),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFCE5E3),
    onErrorContainer = Color(0xFF410E0B),
    background = Color(0xFFF7F8FA),
    onBackground = Color(0xFF171A1F),
    surface = Color(0xFFF7F8FA),
    onSurface = Color(0xFF171A1F),
    surfaceVariant = Color(0xFFECEFF4),
    onSurfaceVariant = Color(0xFF444B55),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFECEFF4),
    surfaceContainerHigh = Color(0xFFE3E7EE),
    outline = Color(0xFF646C77),
    outlineVariant = Color(0xFFC8CFD8),
    inverseSurface = Color(0xFF282D35),
    inverseOnSurface = Color(0xFFF1F3F6),
)

private val DarkM3ColorScheme = darkColorScheme(
    primary = Color(0xFFA8C7FA),
    onPrimary = Color(0xFF041E49),
    primaryContainer = Color(0xFF0842A0),
    onPrimaryContainer = Color(0xFFD3E3FD),
    secondary = Color(0xFF4FD8DB),
    onSecondary = Color(0xFF003737),
    secondaryContainer = Color(0xFF0B3436),
    onSecondaryContainer = Color(0xFF7DE8EA),
    error = Color(0xFFFFAAA5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF451414),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0E1116),
    onBackground = Color(0xFFE8ECF2),
    surface = Color(0xFF0E1116),
    onSurface = Color(0xFFE8ECF2),
    surfaceVariant = Color(0xFF1B202A),
    onSurfaceVariant = Color(0xFFB9C1CE),
    surfaceContainerLowest = Color(0xFF0B0D11),
    surfaceContainerLow = Color(0xFF151921),
    surfaceContainer = Color(0xFF1B202A),
    surfaceContainerHigh = Color(0xFF242B37),
    outline = Color(0xFF8A94A4),
    outlineVariant = Color(0xFF39414F),
    inverseSurface = Color(0xFFE8ECF2),
    inverseOnSurface = Color(0xFF171A1F),
)

private val FirenzeTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.6).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.4).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.3).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 16.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 14.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        lineHeight = 13.sp,
        letterSpacing = 0.4.sp,
    ),
)

val LocalFirenzeColors = staticCompositionLocalOf { LightFirenzeSemanticColors }

@Composable
fun FirenzeBusTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }

    val semanticColors = if (useDark) DarkFirenzeSemanticColors else LightFirenzeSemanticColors
    val colorScheme = if (useDark) DarkM3ColorScheme else LightM3ColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !useDark
            controller.isAppearanceLightNavigationBars = !useDark
        }
    }

    CompositionLocalProvider(LocalFirenzeColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FirenzeTypography,
            content = content,
        )
    }
}

fun parseHexColor(hex: String, fallback: Color = Color(0xFF0B57D0)): Color {
    val clean = hex.removePrefix("#")
    return try {
        val value = clean.toLong(16)
        when (clean.length) {
            6 -> Color((0xFF000000L or value).toInt())
            8 -> Color(value.toInt())
            else -> fallback
        }
    } catch (_: NumberFormatException) {
        fallback
    }
}
