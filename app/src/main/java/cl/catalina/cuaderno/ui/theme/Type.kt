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
 * Tipografía del diseño de Stitch (fontSize del tailwind.config, 1 px = 1 sp):
 * Playfair Display (serif) para títulos grandes, Inter para la interfaz y Caveat para lo
 * manuscrito. Las tres son fuentes variables (un archivo con todos los grosores), licencia OFL.
 */

private fun variable(res: Int, weight: Int) = Font(
    res, weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val InterFamily = FontFamily(variable(R.font.inter, 400), variable(R.font.inter, 500), variable(R.font.inter, 600), variable(R.font.inter, 700))
val SerifFamily = FontFamily(variable(R.font.playfair_display, 500), variable(R.font.playfair_display, 600), variable(R.font.playfair_display, 700))
val HandwritingFamily = FontFamily(variable(R.font.caveat, 400), variable(R.font.caveat, 500), variable(R.font.caveat, 600))

private fun style(family: FontFamily, size: Int, line: Int, tracking: Double, weight: Int) = TextStyle(
    fontFamily = family, fontWeight = FontWeight(weight),
    fontSize = size.sp, lineHeight = line.sp, letterSpacing = tracking.sp,
)

/** Escala del diseño, con sus mismos nombres. */
object TypeScale {
    val displayLg = style(SerifFamily, 36, 44, -0.5, 600)
    val displayLgMobile = style(SerifFamily, 28, 36, -0.25, 600)
    val headlineLg = style(SerifFamily, 26, 34, -0.25, 600)
    val headlineMd = style(SerifFamily, 20, 28, 0.0, 600)
    val titleMd = style(InterFamily, 15, 22, 0.0, 600)
    val bodyLg = style(InterFamily, 15, 22, 0.0, 400)
    val bodyMd = style(InterFamily, 13, 18, 0.0, 400)
    val labelLg = style(InterFamily, 13, 18, 0.1, 500)
    val labelMd = style(InterFamily, 12, 16, 0.2, 500)
    val labelSm = style(InterFamily, 11, 14, 0.3, 500)
    val handwritingLg = style(HandwritingFamily, 22, 28, 0.0, 500)
    val handwritingMd = style(HandwritingFamily, 18, 28, 0.0, 400)
}

/** Títulos grandes de pantalla ("Mis cuadernos"). */
val TitleSerif = TypeScale.displayLg

/** Escala de Material 3 armada con la del diseño (los huecos usan el valor más cercano). */
val Typography = Typography(
    displayLarge = TypeScale.displayLg,
    displayMedium = TypeScale.displayLgMobile,
    displaySmall = TypeScale.headlineLg,
    headlineLarge = TypeScale.headlineLg,
    headlineMedium = TypeScale.headlineMd,
    headlineSmall = TypeScale.headlineMd,
    titleLarge = style(InterFamily, 18, 24, 0.0, 600),
    titleMedium = TypeScale.titleMd,
    titleSmall = style(InterFamily, 13, 18, 0.0, 600),
    bodyLarge = TypeScale.bodyLg,
    bodyMedium = TypeScale.bodyMd,
    bodySmall = style(InterFamily, 12, 16, 0.0, 400),
    labelLarge = TypeScale.labelLg,
    labelMedium = TypeScale.labelMd,
    labelSmall = TypeScale.labelSm,
)
