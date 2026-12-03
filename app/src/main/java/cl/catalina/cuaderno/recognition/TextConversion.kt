package cl.catalina.cuaderno.recognition

import cl.catalina.cuaderno.ink.model.InkTool
import cl.catalina.cuaderno.ink.model.Stroke
import cl.catalina.cuaderno.ink.model.TextElement
import cl.catalina.cuaderno.ink.model.TextMetrics

/** Una línea de escritura: sus trazos (en orden de escritura), su rectángulo y su color. */
class InkLine(val strokes: List<Stroke>, val box: Box, val color: Int)

/** Pasos de "escritura → bloque de texto" que no dependen de ML Kit. */
object TextConversion {

    /** Solo la tinta se convierte (el destacador se deja tal cual). */
    fun convertible(s: Stroke) = s.style.tool != InkTool.HIGHLIGHTER

    /** Agrupa los trazos en líneas (de arriba hacia abajo). */
    fun lines(strokes: List<Stroke>): List<InkLine> {
        val ordered = strokes.sortedBy { it.id }
        val boxes = ordered.map { s -> s.bounds.let { Box(it.left, it.top, it.right, it.bottom) } }
        return LineGrouper.group(boxes).map { idx ->
            val members = idx.map { ordered[it] }
            InkLine(members, idx.map { boxes[it] }.reduce(Box::union), dominantColor(members))
        }
    }

    /** El color con más tinta (más puntos). */
    fun dominantColor(strokes: List<Stroke>): Int =
        strokes.groupBy { it.style.color }.maxByOrNull { (_, l) -> l.sumOf { it.points.size } }?.key ?: 0xFF000000.toInt()

    /**
     * Bloque de texto que ocupa más o menos el lugar de la línea escrita: misma esquina superior
     * izquierda y un tamaño de letra parecido (por la altura, ajustado por el ancho).
     */
    fun textFor(line: InkLine, text: String, font: String): TextElement {
        val b = line.box
        var size = (b.height * 0.9f).coerceIn(MIN_SIZE, MAX_SIZE)
        val measured = TextMetrics.measurer(text, font, size)[0]
        if (measured > 0f) size *= ((b.right - b.left) / measured).coerceIn(0.75f, 1.3f)
        size = size.coerceIn(MIN_SIZE, MAX_SIZE)
        return TextElement(text, font, size, line.color, b.left, b.top - size * 0.15f)
    }

    private const val MIN_SIZE = 6f
    private const val MAX_SIZE = 150f
}
