package com.raqamiyat.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp

enum class AppThemeMode(val key: String, val labelAr: String) {
    DARK("dark", "أسود أبل"),
    LIGHT("light", "أبيض نقي"),
    GOLD("gold", "تيتانيوم ذهبي");

    companion object {
        fun fromKey(raw: String?): AppThemeMode =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: DARK
    }
}

object RaqThemeState {
    var current by mutableStateOf(AppThemeMode.DARK)
}

// Pure Apple iOS 18 / Apple Store Minimalist Palette (Zero Cyber-Neon Clutter)
val RaqObsidian: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFF000000)      // Pure OLED Black
        AppThemeMode.LIGHT -> Color(0xFFF5F5F7)     // Apple Store Warm Light Gray
        AppThemeMode.GOLD -> Color(0xFF0A0908)      // Matte Titanium Black
    }

val RaqDeepNavy: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFF111114)      // iOS Sheet Surface
        AppThemeMode.LIGHT -> Color(0xFFFFFFFF)     // Pure Crisp White
        AppThemeMode.GOLD -> Color(0xFF141210)      // Warm Graphite
    }

val RaqCardSurface: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFF1C1C1F)      // iOS Grouped Card
        AppThemeMode.LIGHT -> Color(0xFFFFFFFF)     // Pure White Card
        AppThemeMode.GOLD -> Color(0xFF1C1917)      // Warm Titanium Card
    }

val RaqCardElevated: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFF28282D)      // Elevated Pill Fill
        AppThemeMode.LIGHT -> Color(0xFFE8E8ED)     // Apple Subtle Gray Fill
        AppThemeMode.GOLD -> Color(0xFF292524)      // Elevated Bronze-Gray
    }

val RaqBorderSubtle: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFF2C2C32)      // Ultra-subtle iOS Hairline
        AppThemeMode.LIGHT -> Color(0xFFE2E2E8)     // Whisper Hairline
        AppThemeMode.GOLD -> Color(0xFF332E29)      // Soft Bronze Hairline
    }

val RaqGold: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFF0A84FF)      // Apple System Blue (Dark)
        AppThemeMode.LIGHT -> Color(0xFF0071E3)     // Apple Store Blue (Light)
        AppThemeMode.GOLD -> Color(0xFFD4AF37)      // Brushed Champagne Gold
    }

val RaqGoldBright: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFF409CFF)      // Bright Apple Blue
        AppThemeMode.LIGHT -> Color(0xFF0071E3)     // Crisp Apple Blue
        AppThemeMode.GOLD -> Color(0xFFF5D061)      // Warm Luminous Gold
    }

val RaqGoldDeep: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFF0066CC)
        AppThemeMode.LIGHT -> Color(0xFF005BB5)
        AppThemeMode.GOLD -> Color(0xFFB8860B)
    }

val RaqCyan: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFF5AC8FA)      // Apple System Teal
        AppThemeMode.LIGHT -> Color(0xFF007AFF)     // iOS Blue
        AppThemeMode.GOLD -> Color(0xFFE2C275)      // Soft Champagne
    }

val RaqCyanDeep: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFF32ADE6)
        AppThemeMode.LIGHT -> Color(0xFF005BB5)
        AppThemeMode.GOLD -> Color(0xFFA68A45)
    }

val RaqEmerald: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFF30D158)      // Apple System Green
        AppThemeMode.LIGHT -> Color(0xFF248A3D)     // Apple Accessible Green
        AppThemeMode.GOLD -> Color(0xFF30D158)
    }

val RaqCoralRed: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFFFF453A)      // Apple System Red
        AppThemeMode.LIGHT -> Color(0xFFD70015)     // Apple Accessible Red
        AppThemeMode.GOLD -> Color(0xFFFF453A)
    }

val RaqTextPrimary: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFFF5F5F7)
        AppThemeMode.LIGHT -> Color(0xFF1D1D1F)     // Iconic Apple Charcoal
        AppThemeMode.GOLD -> Color(0xFFFAF8F5)
    }

val RaqTextSecondary: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFFA1A1A6)
        AppThemeMode.LIGHT -> Color(0xFF515154)
        AppThemeMode.GOLD -> Color(0xFFC7C2BA)
    }

val RaqTextMuted: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFF6E6E73)
        AppThemeMode.LIGHT -> Color(0xFF86868B)
        AppThemeMode.GOLD -> Color(0xFF8E8880)
    }

private val RaqamiyatTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 28.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 25.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 23.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 20.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 13.5.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp
    )
)

@Composable
fun RaqamiyatTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    content: @Composable () -> Unit
) {
    RaqThemeState.current = themeMode
    val scheme = if (themeMode == AppThemeMode.LIGHT) {
        lightColorScheme(
            primary = RaqGold,
            onPrimary = Color.White,
            primaryContainer = Color(0xFFE5F1FB),
            onPrimaryContainer = RaqGold,
            secondary = RaqEmerald,
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFE2F7E9),
            onSecondaryContainer = RaqEmerald,
            tertiary = RaqCyan,
            background = RaqObsidian,
            onBackground = RaqTextPrimary,
            surface = RaqDeepNavy,
            onSurface = RaqTextPrimary,
            surfaceVariant = RaqCardElevated,
            onSurfaceVariant = RaqTextSecondary,
            outline = RaqBorderSubtle,
            error = RaqCoralRed
        )
    } else {
        darkColorScheme(
            primary = RaqGold,
            onPrimary = Color.White,
            primaryContainer = RaqCardElevated,
            onPrimaryContainer = RaqGoldBright,
            secondary = RaqEmerald,
            onSecondary = Color.Black,
            secondaryContainer = RaqCardSurface,
            onSecondaryContainer = RaqEmerald,
            tertiary = RaqCyan,
            background = RaqObsidian,
            onBackground = RaqTextPrimary,
            surface = RaqDeepNavy,
            onSurface = RaqTextPrimary,
            surfaceVariant = RaqCardSurface,
            onSurfaceVariant = RaqTextSecondary,
            outline = RaqBorderSubtle,
            error = RaqCoralRed
        )
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = scheme,
            typography = RaqamiyatTypography,
            content = content
        )
    }
}
