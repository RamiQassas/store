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
    DARK("dark", "الداكن الأنيق"),
    LIGHT("light", "النهاري الفاتح"),
    GOLD("gold", "الأسود الذهبي");

    companion object {
        fun fromKey(raw: String?): AppThemeMode =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: DARK
    }
}

object RaqThemeState {
    var current by mutableStateOf(AppThemeMode.DARK)
}

// Reactive Apple-inspired Semantic Palette (switches live across all screens)
val RaqObsidian: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFF060B14)
        AppThemeMode.LIGHT -> Color(0xFFF3F6FA)
        AppThemeMode.GOLD -> Color(0xFF09090B)
    }

val RaqDeepNavy: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFF0C1525)
        AppThemeMode.LIGHT -> Color(0xFFFFFFFF)
        AppThemeMode.GOLD -> Color(0xFF121216)
    }

val RaqCardSurface: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFF111D33)
        AppThemeMode.LIGHT -> Color(0xFFFFFFFF)
        AppThemeMode.GOLD -> Color(0xFF18181D)
    }

val RaqCardElevated: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFF172844)
        AppThemeMode.LIGHT -> Color(0xFFEAF0F7)
        AppThemeMode.GOLD -> Color(0xFF23232A)
    }

val RaqBorderSubtle: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFF213858)
        AppThemeMode.LIGHT -> Color(0xFFD8E1EC)
        AppThemeMode.GOLD -> Color(0xFF2D2D36)
    }

val RaqGold: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFF0EA5E9)
        AppThemeMode.LIGHT -> Color(0xFF0284C7)
        AppThemeMode.GOLD -> Color(0xFFF59E0B)
    }

val RaqGoldBright: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFF38BDF8)
        AppThemeMode.LIGHT -> Color(0xFF0369A1)
        AppThemeMode.GOLD -> Color(0xFFFBBF24)
    }

val RaqGoldDeep: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFF2563EB)
        AppThemeMode.LIGHT -> Color(0xFF1D4ED8)
        AppThemeMode.GOLD -> Color(0xFFD97706)
    }

val RaqCyan: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFF22D3EE)
        AppThemeMode.LIGHT -> Color(0xFF0891B2)
        AppThemeMode.GOLD -> Color(0xFF38BDF8)
    }

val RaqCyanDeep: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFF0891B2)
        AppThemeMode.LIGHT -> Color(0xFF0E7490)
        AppThemeMode.GOLD -> Color(0xFF0284C7)
    }

val RaqEmerald: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFF10B981)
        AppThemeMode.LIGHT -> Color(0xFF059669)
        AppThemeMode.GOLD -> Color(0xFF10B981)
    }

val RaqCoralRed: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFFF43F5E)
        AppThemeMode.LIGHT -> Color(0xFFE11D48)
        AppThemeMode.GOLD -> Color(0xFFF43F5E)
    }

val RaqTextPrimary: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFFF8FAFC)
        AppThemeMode.LIGHT -> Color(0xFF0F172A)
        AppThemeMode.GOLD -> Color(0xFFFAFAFA)
    }

val RaqTextSecondary: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFFCBD5E1)
        AppThemeMode.LIGHT -> Color(0xFF475569)
        AppThemeMode.GOLD -> Color(0xFFD4D4D8)
    }

val RaqTextMuted: Color
    get() = when (RaqThemeState.current) {
        AppThemeMode.DARK -> Color(0xFF8AA4C2)
        AppThemeMode.LIGHT -> Color(0xFF64748B)
        AppThemeMode.GOLD -> Color(0xFFA1A1AA)
    }

private val RaqamiyatTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 27.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.3).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 21.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.2).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 25.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.5.sp,
        lineHeight = 23.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 20.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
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
            primaryContainer = Color(0xFFE0F2FE),
            onPrimaryContainer = RaqGoldBright,
            secondary = RaqEmerald,
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFD1FAE5),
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
            onPrimary = RaqObsidian,
            primaryContainer = RaqCardElevated,
            onPrimaryContainer = RaqGoldBright,
            secondary = RaqEmerald,
            onSecondary = RaqObsidian,
            secondaryContainer = RaqCardSurface,
            onSecondaryContainer = RaqCyan,
            tertiary = RaqEmerald,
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
