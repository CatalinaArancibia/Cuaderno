@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package cl.catalina.cuaderno.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import cl.catalina.cuaderno.R

/*
 * Tipografía: Inter (sans limpia) para toda la interfaz y Playfair Display (serif) solo para
 * títulos grandes. Ambas son fuentes variables (un archivo con todos los grosores), licencia OFL.
 */

private fun inter(weight: Int) = Font(
    R.font.inter, weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

private fun playfair(weight: Int) = Font(
    R.font.playfair_display, weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val InterFamily = FontFamily(inter(400), inter(500), inter(600), inter(700))
val SerifFamily = FontFamily(playfair(500), playfair(600), playfair(700))

private fun ui(size: Int, line: Int, weight: Int = 400, tracking: Double = 0.0) = TextStyle(
    fontFamily = InterFamily, fontWeight = FontWeight(weight),
    fontSize = size.sp, lineHeight = line.sp, letterSpacing = tracking.sp,
)

private fun serif(size: Int, line: Int, weight: Int = 600) = TextStyle(
    fontFamily = SerifFamily, fontWeight = FontWeight(weight),
    fontSize = size.sp, lineHeight = line.sp, letterSpacing = (-0.5).sp,
)

/** Títulos grandes de pantalla ("Mis cuadernos"). */
val TitleSerif = serif(44, 52)

val Typography = Typography(
    displayLarge = serif(52, 60),
    displayMedium = serif(44, 52),
    displaySmall = serif(36, 44),
    headlineLarge = serif(30, 38),
    headlineMedium = ui(26, 32, 600, -0.3),
    headlineSmall = ui(22, 28, 600, -0.2),
    titleLarge = ui(20, 26, 600, -0.2),
    titleMedium = ui(16, 22, 600),
    titleSmall = ui(14, 20, 600),
    bodyLarge = ui(16, 24),
    bodyMedium = ui(14, 20),
    bodySmall = ui(12, 16),
    labelLarge = ui(14, 20, 500),
    labelMedium = ui(12, 16, 500),
    labelSmall = ui(11, 14, 500, 0.2),
)
