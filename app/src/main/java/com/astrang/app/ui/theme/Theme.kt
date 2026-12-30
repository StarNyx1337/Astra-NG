package com.astrang.app.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val AstraBackground = Color(0xFF0B0F19)
val AstraSurface = Color(0xFF131A2A)
val AstraSurfaceHigh = Color(0xFF1B2438)
val AstraPrimary = Color(0xFF7AA2FF)
val AstraPrimaryDark = Color(0xFF3D6BF2)
val AstraCyan = Color(0xFF5CE1E6)
val AstraSuccess = Color(0xFF4ADE80)
val AstraWarning = Color(0xFFFBBF24)
val AstraError = Color(0xFFFF6B81)
val AstraText = Color(0xFFE6ECFF)
val AstraMuted = Color(0xFF94A3C4)

private val DarkAstraColors = darkColorScheme(
    primary = AstraPrimary,
    onPrimary = Color(0xFF0B1224),
    primaryContainer = Color(0xFF243663),
    onPrimaryContainer = AstraText,
    secondary = AstraCyan,
    onSecondary = Color(0xFF052024),
    tertiary = Color(0xFFB49BFF),
    background = AstraBackground,
    onBackground = AstraText,
    surface = AstraSurface,
    onSurface = AstraText,
    surfaceVariant = AstraSurfaceHigh,
    onSurfaceVariant = AstraMuted,
    outline = Color(0xFF2B3650),
    error = AstraError,
    onError = Color(0xFFFFFFFF),
)

private val LightAstraColors = lightColorScheme(
    primary = AstraPrimaryDark,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD7E3FF),
    onPrimaryContainer = Color(0xFF0F2358),
    secondary = Color(0xFF0E9AA7),
    background = Color(0xFFF4F7FE),
    onBackground = Color(0xFF121A2C),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF121A2C),
    surfaceVariant = Color(0xFFE8EEFA),
    onSurfaceVariant = Color(0xFF55637F),
    outline = Color(0xFFCAD5EB),
    error = Color(0xFFD9304E),
)

private val AstraTypography = Typography(
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 28.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 20.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
)

/** KernelSU 风格的深色卡片式主题；支持跟随系统、浅色与 Android 12+ 动态配色 */
@Composable
fun AstraTheme(
    themeMode: Int = 0, // 0=深色 1=浅色 2=跟随系统
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val darkTheme = if (themeMode == 2) androidx.compose.foundation.isSystemInDarkTheme() else themeMode != 1
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkAstraColors
        else -> LightAstraColors
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = AstraTypography,
        content = content,
    )
}
