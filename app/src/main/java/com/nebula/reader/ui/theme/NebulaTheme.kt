package com.nebula.reader.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

data class NebulaColors(
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val text: Color,
    val muted: Color,
    val line: Color,
    val gold: Color,
    val gold2: Color,
    val green: Color,
    val red: Color,
    val isDark: Boolean
)

val DarkNebulaColors = NebulaColors(
    bg = Color(0xFF100F0E),
    surface = Color(0xFF191715),
    surface2 = Color(0xFF24211D),
    text = Color(0xFFF1EADF),
    muted = Color(0xFF9A9186),
    line = Color(0xFF35302A),
    gold = Color(0xFFC9913D),
    gold2 = Color(0xFFE7B96F),
    green = Color(0xFF5CA99B),
    red = Color(0xFFEF4444),
    isDark = true
)

val LightNebulaColors = NebulaColors(
    bg = Color(0xFFEEE9DF),
    surface = Color(0xFFFFFAF1),
    surface2 = Color(0xFFE6DED1),
    text = Color(0xFF29231B),
    muted = Color(0xFF776E62),
    line = Color(0xFFD5CABB),
    gold = Color(0xFFB77B2E),
    gold2 = Color(0xFFA96D24),
    green = Color(0xFF4C9588),
    red = Color(0xFFDC2626),
    isDark = false
)

val LocalNebulaColors = staticCompositionLocalOf { DarkNebulaColors }

private val NebulaTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 36.sp,
        lineHeight = 40.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 32.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 20.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 10.sp,
        letterSpacing = 1.6.sp
    )
)

@Composable
fun NebulaTheme(
    isDark: Boolean,
    content: @Composable () -> Unit
) {
    val nebulaColors = if (isDark) DarkNebulaColors else LightNebulaColors
    val m3Scheme = if (isDark) {
        darkColorScheme(
            primary = nebulaColors.gold,
            onPrimary = Color(0xFF17110A),
            secondary = nebulaColors.gold2,
            background = nebulaColors.bg,
            surface = nebulaColors.surface,
            surfaceVariant = nebulaColors.surface2,
            onBackground = nebulaColors.text,
            onSurface = nebulaColors.text,
            outline = nebulaColors.line
        )
    } else {
        lightColorScheme(
            primary = nebulaColors.gold,
            onPrimary = Color(0xFFFFFAF1),
            secondary = nebulaColors.gold2,
            background = nebulaColors.bg,
            surface = nebulaColors.surface,
            surfaceVariant = nebulaColors.surface2,
            onBackground = nebulaColors.text,
            onSurface = nebulaColors.text,
            outline = nebulaColors.line
        )
    }

    CompositionLocalProvider(LocalNebulaColors provides nebulaColors) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = NebulaTypography,
            content = content
        )
    }
}
