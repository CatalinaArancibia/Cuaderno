package cl.catalina.cuaderno.ui.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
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
 * Los instrumentos se dibujan con vectores propios (Canvas), vistos de frente y verticales, con la
 * punta arriba. La luz viene de la izquierda: cada cuerpo cilíndrico lleva un degradado horizontal
 * (borde oscuro → brillo → tono medio → borde oscuro). La punta toma el color de la herramienta.
 * Los colores de los materiales (metal, madera, plástico) son parte del dibujo, no de la interfaz.
 */

private val Metal = listOf(Color(0xFF8E9096), Color(0xFFF4F4F6), Color(0xFFC9CBD0), Color(0xFF9A9CA2))
private val WhitePlastic = listOf(Color(0xFFCFCCC6), Color(0xFFFFFFFF), Color(0xFFF2F0EC), Color(0xFFC4C1BA))
private val DarkPlastic = listOf(Color(0xFF26272B), Color(0xFF55565C), Color(0xFF3A3B40), Color(0xFF232428))
private val Wood = listOf(Color(0xFFCFA772), Color(0xFFF1D7AE), Color(0xFFE2BE8A), Color(0xFFC79D66))
private val Gold = listOf(Color(0xFFA9853F), Color(0xFFF3DC9A), Color(0xFFC9A65A), Color(0xFF9C7A36))

/** Degradado cilíndrico entre [left] y [right]. */
private fun cylinder(colors: List<Color>, left: Float, right: Float) = Brush.horizontalGradient(
    0f to colors[0], 0.32f to colors[1], 0.62f to colors[2], 1f to colors[3],
    startX = left, endX = right,
)

/**
 * Dibuja un instrumento. [tip] es el color de la herramienta; [lift] (0..1) intensifica la sombra
 * cuando el instrumento está elegido.
 */
@Composable
fun ToolSprite(tool: ShelfTool, tip: Color, lift: Float, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        drawShadow(tool, lift)
        when (tool) {
            ShelfTool.FOUNTAIN -> drawFountain(tip)
            ShelfTool.PENCIL -> drawPencil(tip)
            ShelfTool.BALLPOINT -> drawBallpoint(tip)
            ShelfTool.HIGHLIGHTER -> drawHighlighter(tip)
            ShelfTool.ERASER -> drawEraser()
            ShelfTool.RULER -> drawRuler()
        }
    }
}

private fun bodyWidth(tool: ShelfTool, w: Float) = w * when (tool) {
    ShelfTool.FOUNTAIN -> 0.46f
    ShelfTool.PENCIL -> 0.44f
    ShelfTool.BALLPOINT -> 0.42f
    ShelfTool.HIGHLIGHTER -> 0.52f
    ShelfTool.ERASER -> 0.56f
    ShelfTool.RULER -> 0.40f
}

/** Sombra suave (dos capas desplazadas) a la derecha y abajo del cuerpo. */
private fun DrawScope.drawShadow(tool: ShelfTool, lift: Float) {
    val bw = bodyWidth(tool, size.width)
    val left = (size.width - bw) / 2f
    val top = size.height * 0.22f
    val base = 0.10f + 0.14f * lift
    val dx = 2.dp.toPx() + 2.dp.toPx() * lift
    val dy = 3.dp.toPx() + 3.dp.toPx() * lift
    val r = CornerRadius(bw / 2f, bw / 2f)
    drawRoundRect(Color.Black.copy(alpha = base * 0.5f), Offset(left + dx * 1.6f, top + dy * 1.6f), Size(bw + 2.dp.toPx(), size.height), r)
    drawRoundRect(Color.Black.copy(alpha = base), Offset(left + dx, top + dy), Size(bw, size.height), r)
}

private fun DrawScope.drawFountain(ink: Color) {
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val bw = bodyWidth(ShelfTool.FOUNTAIN, w)
    val l = cx - bw / 2f
    val r = cx + bw / 2f
    // Cuerpo blanco.
    drawRoundRect(cylinder(WhitePlastic, l, r), Offset(l, h * 0.41f), Size(bw, h), CornerRadius(bw * 0.18f))
    // Anillo de color (muestra la tinta) y anillo dorado.
    drawRect(cylinder(Gold, l, r), Offset(l, h * 0.405f), Size(bw, h * 0.016f))
    drawRect(ink, Offset(l, h * 0.56f), Size(bw, h * 0.022f))
    // Sección de agarre oscura.
    val gw = bw * 0.86f
    drawRoundRect(cylinder(DarkPlastic, cx - gw / 2, cx + gw / 2), Offset(cx - gw / 2, h * 0.27f), Size(gw, h * 0.14f), CornerRadius(gw * 0.12f))
    // Plumín plateado con la punta del color de la tinta.
    val nib = Path().apply {
        moveTo(cx, h * 0.01f)
        cubicTo(cx + bw * 0.12f, h * 0.08f, cx + bw * 0.40f, h * 0.17f, cx + bw * 0.38f, h * 0.28f)
        lineTo(cx - bw * 0.38f, h * 0.28f)
        cubicTo(cx - bw * 0.40f, h * 0.17f, cx - bw * 0.12f, h * 0.08f, cx, h * 0.01f)
        close()
    }
    drawPath(nib, cylinder(Metal, cx - bw * 0.4f, cx + bw * 0.4f))
    val tipPath = Path().apply {
        moveTo(cx, h * 0.01f)
        lineTo(cx + bw * 0.09f, h * 0.06f)
        lineTo(cx - bw * 0.09f, h * 0.06f)
        close()
    }
    drawPath(tipPath, ink)
    drawLine(Color(0xFF55575C), Offset(cx, h * 0.04f), Offset(cx, h * 0.17f), strokeWidth = 0.8.dp.toPx())
    drawCircle(Color(0xFF55575C), radius = bw * 0.06f, center = Offset(cx, h * 0.18f))
    drawPath(nib, Color(0x33000000), style = Stroke(0.6.dp.toPx()))
}

private fun DrawScope.drawPencil(ink: Color) {
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val bw = bodyWidth(ShelfTool.PENCIL, w)
    val l = cx - bw / 2f
    // Cuerpo hexagonal: tres caras visibles.
    val third = bw / 3f
    val faceTop = h * 0.27f
    drawRect(Color(0xFF2B2C30), Offset(l, faceTop), Size(third, h))
    drawRect(Color(0xFF4B4C52), Offset(l + third, faceTop), Size(third, h))
    drawRect(Color(0xFF38393E), Offset(l + 2 * third, faceTop), Size(third, h))
    drawRect(Color(0x26FFFFFF), Offset(l + third + third * 0.15f, faceTop), Size(third * 0.25f, h))
    // Madera afilada (cono) con borde ondulado arriba de las caras.
    val cone = Path().apply {
        moveTo(cx - bw * 0.16f, h * 0.10f)
        lineTo(cx + bw * 0.16f, h * 0.10f)
        lineTo(cx + bw / 2f, faceTop + h * 0.01f)
        quadraticTo(cx + bw / 3f, faceTop - h * 0.02f, cx + bw / 6f, faceTop + h * 0.01f)
        quadraticTo(cx, faceTop - h * 0.02f, cx - bw / 6f, faceTop + h * 0.01f)
        quadraticTo(cx - bw / 3f, faceTop - h * 0.02f, cx - bw / 2f, faceTop + h * 0.01f)
        close()
    }
    drawPath(cone, cylinder(Wood, l, l + bw))
    // Mina del color del lápiz.
    val lead = Path().apply {
        moveTo(cx, h * 0.015f)
        lineTo(cx + bw * 0.17f, h * 0.11f)
        lineTo(cx - bw * 0.17f, h * 0.11f)
        close()
    }
    drawPath(lead, ink)
    drawPath(lead, Brush.horizontalGradient(listOf(Color(0x33FFFFFF), Color.Transparent), startX = cx - bw * 0.17f, endX = cx))
}

private fun DrawScope.drawBallpoint(ink: Color) {
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val bw = bodyWidth(ShelfTool.BALLPOINT, w)
    val l = cx - bw / 2f
    val r = cx + bw / 2f
    // Cuerpo blanco con banda del color de la tinta.
    drawRoundRect(cylinder(WhitePlastic, l, r), Offset(l, h * 0.30f), Size(bw, h), CornerRadius(bw * 0.2f))
    drawRect(ink, Offset(l, h * 0.43f), Size(bw, h * 0.032f))
    drawRect(Color(0x22FFFFFF), Offset(l, h * 0.43f), Size(bw * 0.45f, h * 0.012f))
    // Cono de agarre blanco y punta metálica.
    val grip = Path().apply {
        moveTo(cx - bw * 0.22f, h * 0.17f)
        lineTo(cx + bw * 0.22f, h * 0.17f)
        lineTo(r, h * 0.305f)
        lineTo(l, h * 0.305f)
        close()
    }
    drawPath(grip, cylinder(WhitePlastic, l, r))
    val metal = Path().apply {
        moveTo(cx - bw * 0.05f, h * 0.045f)
        lineTo(cx + bw * 0.05f, h * 0.045f)
        lineTo(cx + bw * 0.22f, h * 0.175f)
        lineTo(cx - bw * 0.22f, h * 0.175f)
        close()
    }
    drawPath(metal, cylinder(Metal, cx - bw * 0.22f, cx + bw * 0.22f))
    // Bolita con la tinta.
    drawCircle(ink, radius = bw * 0.075f, center = Offset(cx, h * 0.04f))
}

private fun DrawScope.drawHighlighter(ink: Color) {
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val bw = bodyWidth(ShelfTool.HIGHLIGHTER, w)
    val l = cx - bw / 2f
    val r = cx + bw / 2f
    val opaque = ink.copy(alpha = 1f)
    // Cuerpo blanco con un punto del color.
    drawRoundRect(cylinder(WhitePlastic, l, r), Offset(l, h * 0.27f), Size(bw, h), CornerRadius(bw * 0.16f))
    drawCircle(opaque, radius = bw * 0.13f, center = Offset(cx, h * 0.45f))
    // Collar translúcido teñido.
    val cw = bw * 0.80f
    drawRoundRect(Color.White, Offset(cx - cw / 2, h * 0.12f), Size(cw, h * 0.16f), CornerRadius(cw * 0.12f))
    drawRoundRect(opaque.copy(alpha = 0.38f), Offset(cx - cw / 2, h * 0.12f), Size(cw, h * 0.16f), CornerRadius(cw * 0.12f))
    drawRoundRect(cylinder(listOf(Color(0x33000000), Color(0x66FFFFFF), Color(0x11FFFFFF), Color(0x33000000)), cx - cw / 2, cx + cw / 2),
        Offset(cx - cw / 2, h * 0.12f), Size(cw, h * 0.16f), CornerRadius(cw * 0.12f))
    // Punta biselada (plana) del color.
    val tw = bw * 0.52f
    val tipPath = Path().apply {
        moveTo(cx - tw / 2, h * 0.075f)
        lineTo(cx + tw / 2, h * 0.025f)
        lineTo(cx + tw / 2, h * 0.125f)
        lineTo(cx - tw / 2, h * 0.125f)
        close()
    }
    drawPath(tipPath, opaque)
    drawPath(tipPath, Brush.horizontalGradient(listOf(Color(0x40FFFFFF), Color(0x00FFFFFF), Color(0x26000000)), startX = cx - tw / 2, endX = cx + tw / 2))
}

private fun DrawScope.drawEraser() {
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val bw = bodyWidth(ShelfTool.ERASER, w)
    val l = cx - bw / 2f
    val r = cx + bw / 2f
    // Goma blanca con la parte de arriba gastada (redondeada).
    drawRoundRect(cylinder(listOf(Color(0xFFD9D7D3), Color(0xFFFFFFFF), Color(0xFFF4F3F1), Color(0xFFCDCAC5)), l, r),
        Offset(l, h * 0.06f), Size(bw, h), CornerRadius(bw * 0.22f))
    // Funda de cartón gris claro.
    drawRect(cylinder(listOf(Color(0xFFC6C8CD), Color(0xFFEDEEF1), Color(0xFFDDDFE3), Color(0xFFBFC1C6)), l, r), Offset(l, h * 0.30f), Size(bw, h))
    drawLine(Color(0x22000000), Offset(l, h * 0.30f), Offset(r, h * 0.30f), strokeWidth = 0.8.dp.toPx())
    drawRect(Color(0xFF9EA1A8), Offset(cx - bw * 0.18f, h * 0.38f), Size(bw * 0.36f, h * 0.012f))
}

private fun DrawScope.drawRuler() {
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val bw = bodyWidth(ShelfTool.RULER, w)
    val l = cx - bw / 2f
    val r = cx + bw / 2f
    val top = h * 0.03f
    val shape = CornerRadius(2.dp.toPx())
    drawRoundRect(cylinder(listOf(Color(0xFFE4E6EA), Color(0xFFFFFFFF), Color(0xFFF5F6F8), Color(0xFFDCDEE2)), l, r), Offset(l, top), Size(bw, h), shape)
    drawRoundRect(Color(0x26000000), Offset(l, top), Size(bw, h), shape, style = Stroke(0.6.dp.toPx()))
    // Marcas en el borde derecho: largas cada 5.
    val step = h * 0.034f
    var y = top + step
    var i = 1
    val tick = lerp(Color(0xFF8E9096), Color(0xFF5C5E64), 0.4f)
    while (y < h) {
        val len = if (i % 5 == 0) bw * 0.5f else bw * 0.26f
        drawLine(tick, Offset(r - len, y), Offset(r, y), strokeWidth = 0.8.dp.toPx())
        y += step
        i++
    }
}
