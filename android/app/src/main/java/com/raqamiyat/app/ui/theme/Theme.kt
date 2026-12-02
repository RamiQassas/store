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

// Official Raqamiyat 1.0.0 Luxury Midnight-Sapphire & Champagne-Gold Palette
val RaqObsidian = Color(0xFF070B16)
val RaqDeepNavy = Color(0xFF0E1629)
val RaqCardSurface = Color(0xFF141F38)
val RaqCardElevated = Color(0xFF1C2B4B)
val RaqBorderSubtle = Color(0xFF283C63)

val RaqGold = Color(0xFFF6B73C)
val RaqGoldBright = Color(0xFFFDE68A)
val RaqGoldDeep = Color(0xFFD98B16)

val RaqCyan = Color(0xFF38BDF8)
val RaqCyanDeep = Color(0xFF0284C7)
val RaqEmerald = Color(0xFF10B981)
val RaqCoralRed = Color(0xFFF43F5E)

val RaqTextPrimary = Color(0xFFF8FAFC)
val RaqTextSecondary = Color(0xFFBAC8DF)
val RaqTextMuted = Color(0xFF7E92B2)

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
