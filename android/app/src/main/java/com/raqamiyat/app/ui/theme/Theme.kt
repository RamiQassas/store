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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * RAQAMIYAT — Centralized Android Design System
 * Philosophy: Apple-Inspired Minimalism • Obsidian Black & Electric Blue
 * Independent Dark Mode & Light Mode (NOT simple color inversion).
 */
enum class AppThemeMode(val key: String, val labelAr: String) {
    DARK("dark", "الوضع الداكن"),
    LIGHT("light", "الوضع النهاري");

    companion object {
        fun fromKey(raw: String?): AppThemeMode =
            if (raw.equals("light", ignoreCase = true)) LIGHT else DARK
    }
}

object RaqThemeState {
    var current by mutableStateOf(AppThemeMode.DARK)
}

object RaqSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 14.dp
    val lg = 20.dp
    val xl = 28.dp
    val xxl = 36.dp
}

object RaqRadius {
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 22.dp
    val xl = 28.dp
    val pill = 50
}

object RaqElevation {
    val none = 0.dp
    val sm = 2.dp
    val md = 6.dp
    val lg = 16.dp
}

object RaqMotion {
    const val Fast = 160
    const val Base = 260
    const val Slow = 420
}

// Central Color Tokens — Reactive across all screens
val RaqObsidian: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFF5F5F7) else Color(0xFF08090C)

val RaqDeepNavy: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFFFFFFF) else Color(0xFF111217)

val RaqCardSurface: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFFFFFFF) else Color(0xFF17181F)

val RaqCardElevated: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFECECF1) else Color(0xFF22242E)

val RaqStudioImageBg: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFF2F3F7) else Color(0xFF1D1F28)

val RaqBorderSubtle: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFE5E5EA) else Color(0xFF282A36)

// Electric Blue Primary Interactive Accent
val RaqGold: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF0071E3) else Color(0xFF0A84FF)

val RaqGoldBright: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF0071E3) else Color(0xFF389BFF)

val RaqGoldDeep: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF005BB5) else Color(0xFF0066CC)

val RaqOnPrimary: Color
    get() = Color.White

val RaqCyan: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF0284C7) else Color(0xFF5AC8FA)

val RaqCyanDeep: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF0369A1) else Color(0xFF0A84FF)

val RaqEmerald: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF1E8E3E) else Color(0xFF30D158)

val RaqCoralRed: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFD70015) else Color(0xFFFF453A)

val RaqTextPrimary: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF1D1D1F) else Color(0xFFF5F5F7)

val RaqTextSecondary: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF515154) else Color(0xFFA1A1A6)

val RaqTextMuted: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF86868B) else Color(0xFF6E6E73)

private val RaqamiyatTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 27.sp,
        lineHeight = 35.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 21.sp,
        lineHeight = 29.sp,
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
            secondaryContainer = Color(0xFFE3F5E8),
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
