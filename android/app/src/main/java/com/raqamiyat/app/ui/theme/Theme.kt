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

// Official Raqamiyat Cyber-Circuit Midnight-Navy & Electric-Cyan Palette
val RaqObsidian = Color(0xFF050B16)
val RaqDeepNavy = Color(0xFF0A1527)
val RaqCardSurface = Color(0xFF0E1D36)
val RaqCardElevated = Color(0xFF142848)
val RaqBorderSubtle = Color(0xFF1D3B5E)

val RaqGold = Color(0xFF06B6D4)
val RaqGoldBright = Color(0xFF22D3EE)
val RaqGoldDeep = Color(0xFF2563EB)

val RaqCyan = Color(0xFF22D3EE)
val RaqCyanDeep = Color(0xFF0891B2)
val RaqEmerald = Color(0xFF14B8A6)
val RaqCoralRed = Color(0xFFF43F5E)

val RaqTextPrimary = Color(0xFFF8FAFC)
val RaqTextSecondary = Color(0xFFCBD5E1)
val RaqTextMuted = Color(0xFF8AA4C2)

private val RaqamiyatDarkScheme = darkColorScheme(
    primary = RaqGold,
    onPrimary = RaqObsidian,
    primaryContainer = Color(0xFF082F49),
    onPrimaryContainer = RaqGoldBright,
    secondary = RaqEmerald,
    onSecondary = RaqObsidian,
    secondaryContainer = Color(0xFF0A2E36),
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
