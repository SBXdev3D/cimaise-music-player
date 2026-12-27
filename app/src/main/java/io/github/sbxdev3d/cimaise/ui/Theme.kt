package io.github.sbxdev3d.cimaise.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.data.ThemeChoice

private val Light = lightColorScheme(
    primary = Color(0xFF14171A),
    onPrimary = Color.White,
    background = Color.White,
    onBackground = Color(0xFF14171A),
    surface = Color.White,
    onSurface = Color(0xFF14171A),
    onSurfaceVariant = Color(0xFF5B6168),
    surfaceVariant = Color(0xFFF0F1F2),
    outlineVariant = Color(0xFFE6E8EA),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFF2F4F5),
    onPrimary = Color(0xFF14171A),
    background = Color(0xFF14171A),
    onBackground = Color(0xFFF2F4F5),
    surface = Color(0xFF14171A),
    onSurface = Color(0xFFF2F4F5),
    onSurfaceVariant = Color(0xFFA4ABB2),
    surfaceVariant = Color(0xFF22272B),
    outlineVariant = Color(0xFF2A2F34),
)

@OptIn(ExperimentalTextApi::class)
private fun hanken(weight: FontWeight) = Font(
    R.font.hanken_grotesk,
    weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

private val Hanken = FontFamily(
    hanken(FontWeight.Normal),
    hanken(FontWeight.Medium),
    hanken(FontWeight.SemiBold),
)

private fun style(size: Int, line: Int, weight: FontWeight, tight: Boolean = false) = TextStyle(
    fontFamily = Hanken,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = weight,
    letterSpacing = if (tight) (-0.02).em else 0.em,
)

private val Type = Typography(
    headlineLarge = style(32, 40, FontWeight.Medium, tight = true),
    headlineMedium = style(28, 34, FontWeight.Medium, tight = true),
    titleLarge = style(20, 28, FontWeight.Medium),
    titleMedium = style(17, 24, FontWeight.SemiBold),
    bodyLarge = style(16, 22, FontWeight.Medium),
    bodyMedium = style(14, 20, FontWeight.Normal),
    labelLarge = style(14, 20, FontWeight.Medium),
    labelMedium = style(13, 18, FontWeight.Medium),
    labelSmall = style(12, 16, FontWeight.Normal),
)

@Composable
fun CimaiseTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, typography = Type, content = content)
}

@Composable
fun ThemeChoice.isDark(): Boolean = when (this) {
    ThemeChoice.System -> isSystemInDarkTheme()
    ThemeChoice.Light -> false
    ThemeChoice.Dark -> true
}
