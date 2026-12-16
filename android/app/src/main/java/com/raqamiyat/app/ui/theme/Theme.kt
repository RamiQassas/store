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
 * Philosophy: Apple-Inspired Minimalism • Obsidian Charcoal & Electric Blue
 * Independent Dark Mode & Light Mode (Porcelain Titanium) + Crisp Arabic Ligature Shaping.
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
    const val Fast = 180
    const val Base = 280
    const val Slow = 440
}

// Central Color Tokens — Reactive across Dark & Light Modes
val RaqObsidian: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFF1F4F9) else Color(0xFF07090E)

val RaqDeepNavy: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFFFFFFF) else Color(0xFF10131C)

val RaqCardSurface: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFFFFFFF) else Color(0xFF161923)

val RaqCardElevated: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFE9EEF6) else Color(0xFF202432)

val RaqStudioImageBg: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFF7F9FC) else Color(0xFF1C202C)

val RaqBorderSubtle: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFDDE3EE) else Color(0xFF262A38)

val RaqCardStroke: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFE3E8F2) else Color(0xFF222634)

// Primary Interactive Accent — Electric Blue
val RaqGold: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF0057FF) else Color(0xFF0A84FF)

val RaqGoldBright: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF0057FF) else Color(0xFF47A3FF)

val RaqGoldDeep: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF0041C2) else Color(0xFF0066CC)

val RaqOnPrimary: Color
    get() = Color.White

val RaqCyan: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF0284C7) else Color(0xFF5AC8FA)

val RaqCyanDeep: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF0369A1) else Color(0xFF0A84FF)

val RaqEmerald: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF15803D) else Color(0xFF30D158)

val RaqCoralRed: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFDC2626) else Color(0xFFFF453A)

val RaqTextPrimary: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF0B1220) else Color(0xFFF5F7FA)

val RaqTextSecondary: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF3F4B61) else Color(0xFFA7B0C0)

val RaqTextMuted: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF64748B) else Color(0xFF7B8498)

// NOTE: letterSpacing MUST remain 0.sp for Arabic Typography so cursive ligatures never wrap the last letter!
private val RaqamiyatTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 26.sp,
        lineHeight = 34.sp,
        letterSpacing = 0.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 21.sp,
        lineHeight = 29.sp,
        letterSpacing = 0.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 25.sp,
        letterSpacing = 0.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 23.sp,
        letterSpacing = 0.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 13.5.sp,
        letterSpacing = 0.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.sp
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
            primaryContainer = Color(0xFFE3ECFF),
            onPrimaryContainer = RaqGold,
            secondary = RaqEmerald,
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFDCFCE7),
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
