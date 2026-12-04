package cl.catalina.cuaderno.ui.canvas

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp

/** Instrumentos de la repisa, de izquierda a derecha. */
enum class ShelfTool(val label: String) {
    FOUNTAIN("Pluma"),
    PENCIL("Lápiz"),
    BALLPOINT("Bolígrafo"),
    HIGHLIGHTER("Destacador"),
    ERASER("Borrador"),
    RULER("Regla"),
}

/*
 * Los instrumentos se dibujan con vectores propios a partir de los SVG del diseño de Stitch
 * (docs/referencias/editor.html): mismas coordenadas (viewBox de 36 × 68, o 32 × 68 centrado),
 * mismos degradados, más algunos detalles (brillos, bordes finos, vetas, clip).
 * La tinta (plumín, anillo, punta) toma el color de la herramienta. Los colores de los
 * materiales (metal, madera, plástico) son parte del dibujo, no de la interfaz.
 */

private const val VB_W = 36f
private const val VB_H = 68f

/** Gradiente horizontal entre x0 y x1 (unidades del viewBox) con paradas (posición, color). */
private fun hGrad(x0: Float, x1: Float, vararg stops: Pair<Float, Color>) =
    Brush.horizontalGradient(*stops, startX = x0, endX = x1)

private fun c(hex: Long) = Color(hex)

/**
 * Dibuja un instrumento. [tip] es el color de la herramienta (se usa sin transparencia);
 * [lift] (0..1) pasa de la sombra de reposo a la de la herramienta elegida
 * (drop-shadow 0 3 5 / .10 → 0 10 12 / .22).
 */
@Composable
fun ToolSprite(tool: ShelfTool, tip: Color, lift: Float, modifier: Modifier = Modifier) {
    val ink = tip.copy(alpha = 1f)
    Canvas(modifier) {
        // Como un SVG con preserveAspectRatio xMidYMid: escala uniforme y centrado.
        val s = minOf(size.width / VB_W, size.height / VB_H)
        val dx = (size.width - VB_W * s) / 2f
        val dy = (size.height - VB_H * s) / 2f
        withTransform({
            translate(dx, dy)
            scale(s, s, Offset.Zero)
        }) {
            val narrow = tool == ShelfTool.PENCIL || tool == ShelfTool.BALLPOINT
            translate(if (narrow) 2f else 0f, 0f) {
                drawSilhouetteShadow(silhouette(tool), lift, s)
                when (tool) {
                    ShelfTool.FOUNTAIN -> drawFountain(ink)
                    ShelfTool.PENCIL -> drawPencil(ink)
                    ShelfTool.BALLPOINT -> drawBallpoint(ink)
                    ShelfTool.HIGHLIGHTER -> drawHighlighter(ink)
                    ShelfTool.ERASER -> drawEraser()
                    ShelfTool.RULER -> drawRuler()
                }
            }
        }
    }
}

/** Contorno aproximado de cada instrumento (para su sombra), en unidades del viewBox. */
private fun silhouette(tool: ShelfTool): Path = Path().apply {
    when (tool) {
        ShelfTool.FOUNTAIN -> { moveTo(18f, 2f); lineTo(25f, 24f); lineTo(26f, 68f); lineTo(10f, 68f); lineTo(11f, 24f); close() }
        ShelfTool.PENCIL -> { moveTo(16f, 4f); lineTo(22f, 22f); lineTo(22f, 68f); lineTo(10f, 68f); lineTo(10f, 22f); close() }
        ShelfTool.BALLPOINT -> { moveTo(16f, 4f); lineTo(21f, 21f); lineTo(21.5f, 68f); lineTo(10.5f, 68f); lineTo(11f, 21f); close() }
        ShelfTool.HIGHLIGHTER -> {
            moveTo(14f, 6f); lineTo(22f, 3f); lineTo(22f, 15f); lineTo(26.5f, 23f); lineTo(26.5f, 68f)
            lineTo(9.5f, 68f); lineTo(9.5f, 23f); lineTo(14f, 15f); close()
        }
        ShelfTool.ERASER -> {
            moveTo(10f, 10f); cubicTo(10f, 7.5f, 12f, 6f, 18f, 6f); cubicTo(24f, 6f, 26f, 7.5f, 26f, 10f)
            lineTo(26.5f, 68f); lineTo(9.5f, 68f); close()
        }
        ShelfTool.RULER -> addRect(androidx.compose.ui.geometry.Rect(8f, 6f, 28f, 68f))
    }
}

/**
 * Sombra de la silueta (filter: drop-shadow del diseño) en el tono rgba(28, 28, 24, a).
 * Usa sombras de Paint (Android 9+ con aceleración por hardware); antes no se dibuja.
 */
private fun DrawScope.drawSilhouetteShadow(path: Path, lift: Float, scale: Float) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
    val y = (3f + 7f * lift).dp.toPx() / scale
    val blur = (5f + 7f * lift).dp.toPx() / scale
    val alpha = 0.10f + 0.12f * lift
    drawIntoCanvas { canvas ->
        val nc = canvas.nativeCanvas
        val ap = path.asAndroidPath()
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.BLACK
            setShadowLayer(blur * 0.866f, 0f, y, Color(28, 28, 24).copy(alpha = alpha).toArgb())
        }
        nc.save()
        nc.clipOutPath(ap) // como drop-shadow: la sombra no se ve a través del instrumento
        nc.drawPath(ap, paint)
        nc.restore()
    }
}

private fun DrawScope.specular(x0: Float, y0: Float, x1: Float, y1: Float, alpha: Float, width: Float) =
    drawLine(Color.White.copy(alpha = alpha), Offset(x0, y0), Offset(x1, y1), strokeWidth = width)

// ------------------------------------------------------------------ pluma

private fun DrawScope.drawFountain(ink: Color) {
    val body = hGrad(10f, 26f, 0f to c(0xFF27272A), 0.35f to c(0xFF52525B), 0.70f to c(0xFF18181B), 1f to c(0xFF09090B))
    val gold = hGrad(12f, 24f, 0f to c(0xFFD4AF37), 0.45f to c(0xFFFDE68A), 1f to c(0xFFB45309))
    // Plumín dorado, con el lado derecho en sombra.
    val nib = Path().apply { moveTo(18f, 2f); lineTo(24f, 18f); lineTo(12f, 18f); close() }
    drawPath(nib, gold)
    drawPath(Path().apply { moveTo(18f, 2f); lineTo(24f, 18f); lineTo(21.5f, 18f); close() }, Color.Black.copy(alpha = 0.10f))
    drawPath(nib, c(0xFF92400E), style = Stroke(0.6f))
    // Hendidura y respiradero con la tinta actual.
    drawLine(c(0xFF1A1917), Offset(18f, 2f), Offset(18f, 11f), strokeWidth = 0.9f)
    drawCircle(ink, radius = 1.2f, center = Offset(18f, 11.5f))
    drawCircle(Color.White.copy(alpha = 0.35f), radius = 0.4f, center = Offset(17.6f, 11.1f))
    // Collar de agarre.
    drawRoundRect(c(0xFF18181B), Offset(11.5f, 18f), Size(13f, 6f), CornerRadius(1.5f))
    specular(13.5f, 18.6f, 13.5f, 23.4f, 0.18f, 0.9f)
    // Anillo indicador de tinta.
    drawRoundRect(ink, Offset(11f, 24f), Size(14f, 3.5f), CornerRadius(1f))
    drawRoundRect(
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.30f), Color.Transparent), startY = 24f, endY = 27.5f),
        Offset(11f, 24f), Size(14f, 3.5f), CornerRadius(1f),
    )
    // Cañón con brillo especular y clip dorado.
    drawPath(Path().apply { moveTo(11f, 27.5f); lineTo(25f, 27.5f); lineTo(26f, 68f); lineTo(10f, 68f); close() }, body)
    specular(14.5f, 28f, 14.2f, 68f, 0.22f, 1.4f)
    specular(22.8f, 28f, 23.4f, 68f, 0.06f, 0.6f)
    drawRoundRect(gold, Offset(20.6f, 30f), Size(1.6f, 22f), CornerRadius(0.8f))
}

// ------------------------------------------------------------------ lápiz

private fun DrawScope.drawPencil(lead: Color) {
    val wood = hGrad(10f, 22f, 0f to c(0xFFE7C697), 0.5f to c(0xFFF5DFBA), 1f to c(0xFFC89F68))
    val body = hGrad(10f, 22f, 0f to c(0xFF6B7280), 0.4f to c(0xFF9CA3AF), 1f to c(0xFF4B5563))
    // Madera afilada con vetas.
    drawPath(Path().apply { moveTo(13.5f, 11f); lineTo(18.5f, 11f); lineTo(22f, 22f); lineTo(10f, 22f); close() }, wood)
    drawLine(c(0x80C89F68), Offset(15f, 12f), Offset(13.2f, 21.5f), strokeWidth = 0.4f)
    drawLine(c(0x66C89F68), Offset(17.2f, 12f), Offset(19.4f, 21.5f), strokeWidth = 0.4f)
    // Mina del color del lápiz.
    drawPath(Path().apply { moveTo(16f, 4f); lineTo(18.5f, 11f); lineTo(13.5f, 11f); close() }, lead)
    drawPath(Path().apply { moveTo(16f, 4f); lineTo(16.9f, 11f); lineTo(13.5f, 11f); close() }, Color.White.copy(alpha = 0.18f))
    // Cuerpo hexagonal con borde ondulado donde termina la pintura.
    drawRect(body, Offset(10f, 23f), Size(12f, 45f))
    val wave = Path().apply {
        moveTo(10f, 22.6f)
        quadraticTo(12f, 21.2f, 14f, 22.6f); quadraticTo(16f, 21.2f, 18f, 22.6f); quadraticTo(20f, 21.2f, 22f, 22.6f)
        lineTo(22f, 24f); lineTo(10f, 24f); close()
    }
    drawPath(wave, body)
    drawLine(Color.White.copy(alpha = 0.25f), Offset(14f, 22.5f), Offset(14f, 68f), strokeWidth = 1f)
    drawLine(Color.Black.copy(alpha = 0.12f), Offset(18f, 22.5f), Offset(18f, 68f), strokeWidth = 1f)
}

// ------------------------------------------------------------------ bolígrafo

private fun DrawScope.drawBallpoint(ink: Color) {
    val body = hGrad(10.5f, 21.5f, 0f to c(0xFFCBD5E1), 0.4f to c(0xFFF8FAFC), 1f to c(0xFF94A3B8))
    // Cono de la punta.
    val cone = Path().apply { moveTo(14.5f, 6.5f); lineTo(17.5f, 6.5f); lineTo(20.5f, 21f); lineTo(11.5f, 21f); close() }
    drawPath(cone, hGrad(11.5f, 20.5f, 0f to c(0xFFE2E8F0), 0.45f to Color.White, 1f to c(0xFFCBD5E1)))
    drawPath(cone, c(0xFF94A3B8), style = Stroke(0.5f))
    // Bolita con la tinta.
    drawCircle(ink, radius = 1.4f, center = Offset(16f, 5.5f))
    drawCircle(Color.White.copy(alpha = 0.45f), radius = 0.45f, center = Offset(15.5f, 5f))
    // Cuello del color de la tinta.
    drawRoundRect(ink, Offset(11f, 21f), Size(10f, 3.5f), CornerRadius(1f))
    drawRoundRect(
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.Transparent), startY = 21f, endY = 24.5f),
        Offset(11f, 21f), Size(10f, 3.5f), CornerRadius(1f),
    )
    // Cañón plateado y clip.
    drawRoundRect(body, Offset(10.5f, 24.5f), Size(11f, 43.5f), CornerRadius(1f))
    specular(13.2f, 25f, 13.2f, 68f, 0.35f, 0.9f)
    drawRoundRect(c(0xFF94A3B8), Offset(18.6f, 27f), Size(1.4f, 18f), CornerRadius(0.7f))
}

// ------------------------------------------------------------------ destacador

private fun DrawScope.drawHighlighter(ink: Color) {
    val body = hGrad(9.5f, 26.5f, 0f to c(0xFFE5E7EB), 0.35f to Color.White, 1f to c(0xFFD1D5DB))
    val light = lerp(ink, Color.White, 0.30f)
    // Punta biselada de fieltro.
    val tipPath = Path().apply { moveTo(14f, 6f); lineTo(22f, 3f); lineTo(22f, 15f); lineTo(14f, 15f); close() }
    drawPath(tipPath, ink)
    drawPath(tipPath, hGrad(14f, 22f, 0f to Color.White.copy(alpha = 0.25f), 0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.10f)))
    drawPath(tipPath, lerp(ink, Color.Black, 0.12f), style = Stroke(0.5f))
    // Collar (tono más claro de la tinta).
    drawPath(Path().apply { moveTo(12f, 15f); lineTo(24f, 15f); lineTo(26f, 23f); lineTo(10f, 23f); close() }, light)
    drawPath(Path().apply { moveTo(12f, 15f); lineTo(14.5f, 15f); lineTo(13f, 23f); lineTo(10f, 23f); close() }, Color.White.copy(alpha = 0.25f))
    // Cuerpo ancho y banda de color.
    drawRoundRect(body, Offset(9.5f, 23f), Size(17f, 45f), CornerRadius(2f))
    drawRoundRect(ink, Offset(11.5f, 29f), Size(13f, 3f), CornerRadius(1.5f))
    specular(12.6f, 33.5f, 12.6f, 68f, 0.55f, 1.1f)
}

// ------------------------------------------------------------------ borrador

private fun DrawScope.drawEraser() {
    // Goma blanca biselada.
    val rubber = Path().apply {
        moveTo(10f, 10f); cubicTo(10f, 7.5f, 12f, 6f, 18f, 6f); cubicTo(24f, 6f, 26f, 7.5f, 26f, 10f)
        lineTo(26f, 25f); lineTo(10f, 25f); close()
    }
    drawPath(rubber, hGrad(10f, 26f, 0f to c(0xFFE5E7EB), 0.35f to c(0xFFF9FAFB), 1f to c(0xFFE5E7EB)))
    drawPath(rubber, c(0xFFD1D5DB), style = Stroke(0.7f))
    drawLine(c(0xB3D1D5DB), Offset(13f, 9f), Offset(16.5f, 8.2f), strokeWidth = 0.5f)
    // Funda terracota.
    drawRoundRect(
        hGrad(9.5f, 26.5f, 0f to c(0xFFD06A50), 0.4f to c(0xFFE88B71), 1f to c(0xFFC4604A)),
        Offset(9.5f, 25f), Size(17f, 43f), CornerRadius(2f),
    )
    drawRect(c(0xFFF4A28C), Offset(9.5f, 25f), Size(17f, 5f))
    drawLine(Color.Black.copy(alpha = 0.10f), Offset(9.5f, 30f), Offset(26.5f, 30f), strokeWidth = 0.5f)
    specular(12.8f, 31f, 12.8f, 68f, 0.18f, 1f)
}

// ------------------------------------------------------------------ regla

private fun DrawScope.drawRuler() {
    // Regla acrílica translúcida con reflejo.
    drawRoundRect(c(0xD9E2E8F0), Offset(8f, 6f), Size(20f, 62f), CornerRadius(2f))
    drawRoundRect(
        hGrad(8f, 28f, 0f to Color.White.copy(alpha = 0f), 0.3f to Color.White.copy(alpha = 0.45f), 1f to Color.White.copy(alpha = 0f)),
        Offset(8f, 6f), Size(20f, 62f), CornerRadius(2f),
    )
    drawRoundRect(c(0xFF94A3B8), Offset(8f, 6f), Size(20f, 62f), CornerRadius(2f), style = Stroke(0.8f))
    // Marcas: largas y cortas alternadas cada 4 unidades (como el diseño), hasta abajo.
    var y = 12f
    var long = true
    while (y < 68f) {
        if (long) {
            drawLine(c(0xFF475569), Offset(8f, y), Offset(15f, y), strokeWidth = 1f)
            drawCircle(c(0xFF64748B), radius = 0.55f, center = Offset(18f, y))
        } else {
            drawLine(c(0xFF64748B), Offset(8f, y), Offset(12f, y), strokeWidth = 0.8f)
        }
        y += 4f
        long = !long
    }
}
