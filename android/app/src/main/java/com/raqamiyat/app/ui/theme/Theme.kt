package com.raqamiyat.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp

// Official Raqamiyat 1.0.0 Luxury Fintech & Digital Store Palette
val RaqObsidian = Color(0xFF060A14)
val RaqDeepNavy = Color(0xFF0C1324)
val RaqCardSurface = Color(0xFF121C32)
val RaqCardElevated = Color(0xFF192642)
val RaqBorderSubtle = Color(0xFF243556)

val RaqGold = Color(0xFFF5B027)
val RaqGoldBright = Color(0xFFFDE047)
val RaqGoldDeep = Color(0xFFD97706)

val RaqCyan = Color(0xFF22D3EE)
val RaqCyanDeep = Color(0xFF0891B2)
val RaqEmerald = Color(0xFF10B981)
val RaqCoralRed = Color(0xFFEF4444)

val RaqTextPrimary = Color(0xFFF8FAFC)
val RaqTextSecondary = Color(0xFFB4C2D8)
val RaqTextMuted = Color(0xFF7B8CA8)

private val RaqamiyatDarkScheme = darkColorScheme(
    primary = RaqGold,
    onPrimary = RaqObsidian,
    primaryContainer = Color(0xFF3B2A0A),
    onPrimaryContainer = RaqGoldBright,
    secondary = RaqCyan,
    onSecondary = RaqObsidian,
    secondaryContainer = Color(0xFF0C2D3E),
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

private val RaqamiyatTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 26.sp,
        lineHeight = 36.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 21.sp,
        lineHeight = 30.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 26.sp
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
        fontSize = 14.sp,
        lineHeight = 22.sp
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
fun RaqamiyatTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = RaqamiyatDarkScheme,
            typography = RaqamiyatTypography,
            content = content
        )
    }
}
