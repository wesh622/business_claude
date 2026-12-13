package com.headscroll.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Identité visuelle : thème sombre unique (l'app s'utilise en regardant des vidéos, souvent le soir),
 * violet de marque + dégradé violet → rose → cyan pour les éléments forts, vert menthe pour « actif ».
 * Pas de couleurs dynamiques (Material You) : la marque reste reconnaissable sur tous les téléphones.
 */
object HsColors {
    val Background = Color(0xFF0A0A12)
    val Surface = Color(0xFF14141F)
    val SurfaceHigh = Color(0xFF1C1C2B)
    val Outline = Color(0xFF2C2C40)
    val Violet = Color(0xFF7C5CFF)
    val VioletSoft = Color(0xFFB4A3FF)
    val Pink = Color(0xFFFF5CA8)
    val Cyan = Color(0xFF3DD6FF)
    val Mint = Color(0xFF2EE6A8)
    val Amber = Color(0xFFFFC24D)
    val Danger = Color(0xFFFF6B6B)
    val TextPrimary = Color(0xFFF4F3FF)
    val TextSecondary = Color(0xFFA09EB8)
}

object HsBrushes {
    val Brand = Brush.linearGradient(listOf(HsColors.Violet, HsColors.Pink))
    val BrandWide = Brush.linearGradient(listOf(HsColors.Violet, HsColors.Pink, HsColors.Cyan))
    val Active = Brush.linearGradient(listOf(HsColors.Mint, HsColors.Cyan))
    val Screen = Brush.verticalGradient(listOf(Color(0xFF17122E), HsColors.Background, HsColors.Background))
}

val Brand = HsColors.Violet

private val Colors = darkColorScheme(
    primary = HsColors.Violet,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF2B2160),
    onPrimaryContainer = HsColors.VioletSoft,
    secondary = HsColors.Mint,
    onSecondary = Color(0xFF00281B),
    secondaryContainer = Color(0xFF123B30),
    onSecondaryContainer = HsColors.Mint,
    tertiary = HsColors.Amber,
    onTertiary = Color(0xFF2E2000),
    background = HsColors.Background,
    onBackground = HsColors.TextPrimary,
    surface = HsColors.Surface,
    onSurface = HsColors.TextPrimary,
    surfaceVariant = HsColors.SurfaceHigh,
    onSurfaceVariant = HsColors.TextSecondary,
    surfaceContainer = HsColors.Surface,
    surfaceContainerHigh = HsColors.SurfaceHigh,
    surfaceContainerHighest = Color(0xFF242436),
    surfaceContainerLow = HsColors.Surface,
    outline = HsColors.Outline,
    outlineVariant = Color(0xFF22222F),
    error = HsColors.Danger,
)

private val base = Typography()
private val AppTypography = Typography(
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp),
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
)

@Composable
fun HeadScrollTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, typography = AppTypography, shapes = AppShapes, content = content)
}
