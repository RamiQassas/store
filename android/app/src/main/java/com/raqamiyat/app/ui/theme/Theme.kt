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
import androidx.compose.ui.graphics.Brush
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

// Central Color Tokens — Midnight Titanium (Dark) & Luminous Porcelain (Light)
val RaqObsidian: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFF3F6FB) else Color(0xFF04070F)

val RaqDeepNavy: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFFFFFFF) else Color(0xFF0C1220)

val RaqCardSurface: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFFFFFFF) else Color(0xFF101728)

val RaqCardElevated: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFE9EFF9) else Color(0xFF17223B)

val RaqStudioImageBg: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFF6F9FE) else Color(0xFFF8FAFF)

val RaqBorderSubtle: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFD9E2F2) else Color(0xFF1E2B45)

val RaqCardStroke: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFE1E8F5) else Color(0xFF21304D)

// Primary Interactive Accent — Vivid Electric Cobalt & Arctic Cyan
val RaqGold: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF0057FF) else Color(0xFF168BFF)

val RaqGoldBright: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF2E7BFF) else Color(0xFF56B2FF)

val RaqGoldDeep: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF003EC4) else Color(0xFF0062CC)

val RaqOnPrimary: Color
    get() = Color.White

val RaqCyan: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF0284C7) else Color(0xFF38BDF8)

val RaqCyanDeep: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF0369A1) else Color(0xFF0EA5E9)

val RaqEmerald: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF059669) else Color(0xFF22D39A)

val RaqWarmAmber: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFD97706) else Color(0xFFFBBF24)

val RaqCoralRed: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFDC2626) else Color(0xFFFF4D4F)

val RaqTextPrimary: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF0B1324) else Color(0xFFF8FAFC)

val RaqTextSecondary: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF42516B) else Color(0xFFA6B4CC)

val RaqTextMuted: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF6B7B95) else Color(0xFF7B8AA6)

val RaqGlassTint: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xF2FFFFFF) else Color(0xE60F172A)

val RaqGlassRim: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFD6E2F5) else Color(0xFF2B3E63)

val RaqElectricGradient: Brush
    get() = Brush.linearGradient(
        if (RaqThemeState.current == AppThemeMode.LIGHT) {
            listOf(Color(0xFF0057FF), Color(0xFF0284C7))
        } else {
            listOf(Color(0xFF168BFF), Color(0xFF38BDF8))
        }
    )

val RaqAmbientAuraBrush: Brush
    get() = Brush.verticalGradient(
        if (RaqThemeState.current == AppThemeMode.LIGHT) {
            listOf(
                Color(0xFF0057FF).copy(alpha = 0.08f),
                Color(0xFF38BDF8).copy(alpha = 0.03f),
                Color.Transparent
            )
        } else {
            listOf(
                Color(0xFF0A84FF).copy(alpha = 0.16f),
                Color(0xFF38BDF8).copy(alpha = 0.05f),
                Color.Transparent
            )
        }
    )

// Theme-aware Showcase / Hero / Wallet / Profile Card Tokens (Light Porcelain-Sapphire vs Dark Midnight Cobalt)
val RaqShowcaseSurface: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFF0F6FF) else Color(0xFF060B18)

val RaqShowcaseBrush: Brush
    get() = Brush.linearGradient(
        if (RaqThemeState.current == AppThemeMode.LIGHT) {
            listOf(Color(0xFFFFFFFF), Color(0xFFEEF4FF), Color(0xFFE1ECFF))
        } else {
            listOf(Color(0xFF050914), Color(0xFF0E1D3D), Color(0xFF071329))
        }
    )

val RaqShowcaseBorder: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFFBFD6FF) else Color(0xFF284172)

val RaqShowcaseGlowColor: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF2563EB) else Color(0xFF168BFF)

val RaqShowcaseTextPrimary: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF0B1324) else Color.White

val RaqShowcaseTextSecondary: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF425573) else Color(0xFFBDCAE0)

val RaqShowcasePillBg: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF0057FF).copy(alpha = 0.10f) else Color(0xFF168BFF).copy(alpha = 0.22f)

val RaqShowcasePillBorder: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF0057FF).copy(alpha = 0.28f) else Color(0xFF56B2FF).copy(alpha = 0.45f)

val RaqShowcasePillText: Color
    get() = if (RaqThemeState.current == AppThemeMode.LIGHT) Color(0xFF0047D6) else Color(0xFF93C5FD)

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
