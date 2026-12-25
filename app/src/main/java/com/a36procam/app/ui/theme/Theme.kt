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

val OledBlack = Color(0xFF000000)
val SurfaceObsidian = Color(0xFF111318)
val SurfaceGlass = Color(0xCC12141A)
val BorderHairline = Color(0xFF282D38)
val CinemaGold = Color(0xFFF5C542)
val CinemaGoldDim = Color(0x33F5C542)
val RecRed = Color(0xFFFF3B30)
val HorizonGreen = Color(0xFF34D399)
val HdrCyan = Color(0xFF38BDF8)
val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xFF94A3B8)

private val A36ColorScheme = darkColorScheme(
    primary = CinemaGold,
    onPrimary = Color.Black,
    secondary = HdrCyan,
    onSecondary = Color.Black,
    background = OledBlack,
    onBackground = TextPrimary,
    surface = SurfaceObsidian,
    onSurface = TextPrimary,
    surfaceVariant = Color(0xFF1B1F27),
    onSurfaceVariant = TextSecondary,
    error = RecRed,
    outline = BorderHairline
)

private val A36Typography = Typography(
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        letterSpacing = 0.2.sp,
        color = TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        letterSpacing = 0.4.sp,
        color = TextPrimary
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        letterSpacing = 0.8.sp,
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
        colorScheme = A36ColorScheme,
        typography = A36Typography,
        content = content
    )
}
