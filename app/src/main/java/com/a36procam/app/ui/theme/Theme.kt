package com.a36procam.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Authentic Sony Alpha / FX3 Cinema Line OLED palette
val OledBlack = Color(0xFF000000)
val SurfaceObsidian = Color(0xFF0D0E12)
val SurfacePanel = Color(0xFF14161B)
val SurfaceGlass = Color(0xD90A0B0E)
val BorderHairline = Color(0xFF2D313A)
val SonyOrange = Color(0xFFFF6A00)
val SonyOrangeDim = Color(0x33FF6A00)
val CinemaGold = SonyOrange // Backwards-compatible alias
val RecRed = Color(0xFFFF2D20)
val HorizonGreen = Color(0xFF22C55E)
val HdrCyan = Color(0xFF00D4FF)
val FocusAmber = Color(0xFFFFC107)
val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xFF9CA3AF)

// Sony MENU rail colors
val SonyMenuRed = Color(0xFFE11D48)
val SonyMenuBlue = Color(0xFF0EA5E9)
val SonyMenuPurple = Color(0xFF8B5CF6)
val SonyMenuGreen = Color(0xFF10B981)
val SonyMenuYellow = Color(0xFFF59E0B)

private val A36SonyColorScheme = darkColorScheme(
    primary = SonyOrange,
    onPrimary = Color.Black,
    secondary = HdrCyan,
    onSecondary = Color.Black,
    background = OledBlack,
    onBackground = TextPrimary,
    surface = SurfaceObsidian,
    onSurface = TextPrimary,
    surfaceVariant = SurfacePanel,
    onSurfaceVariant = TextSecondary,
    error = RecRed,
    outline = BorderHairline
)

private val A36Typography = Typography(
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 17.sp,
        letterSpacing = 0.5.sp,
        color = TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        letterSpacing = 0.4.sp,
        color = TextPrimary
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        letterSpacing = 0.5.sp,
        color = TextPrimary
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        letterSpacing = 0.3.sp,
        color = TextSecondary
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        color = TextPrimary
    )
)

@Composable
fun A36ProCamTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = A36SonyColorScheme,
        typography = A36Typography,
        content = content
    )
}
