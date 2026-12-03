package cl.catalina.cuaderno.ink

import android.graphics.Canvas
import android.graphics.Paint

/** Tipos de hoja. Se guardan por nombre en la base de datos. */
enum class PaperType(val label: String) {
    BLANK("Blanca"),
    LINED("Rayada"),
    DOTTED("Punteada"),
    GRID("Cuadriculada");

    companion object {
        fun from(name: String?): PaperType = entries.firstOrNull { it.name == name } ?: BLANK
    }
}

/** Colores de papel, con el color de sus líneas y puntos. */
enum class PaperColor(val label: String, val argb: Int, val lineArgb: Int, val dotArgb: Int) {
    WHITE("Blanco", 0xFFFFFFFF.toInt(), 0xFFBFD0E3.toInt(), 0xFFA3AFBC.toInt()),
    CREAM("Crema", 0xFFFBF5E6.toInt(), 0xFFD6C8A8.toInt(), 0xFFB5A88C.toInt()),
    DARK("Oscuro", 0xFF2A2B2F.toInt(), 0x40FFFFFF, 0x70FFFFFF);

    companion object {
        fun from(name: String?): PaperColor = entries.firstOrNull { it.name == name } ?: WHITE
    }
}

data class PaperSpec(val type: PaperType = PaperType.BLANK, val color: PaperColor = PaperColor.WHITE)

/**
 * Dibuja el patrón de la hoja en coordenadas de página (puntos tipográficos).
 * Medidas: rayado cada 24 pt (8,5 mm), puntos cada 17 pt (6 mm), cuadros de 5 mm.
 */
object PaperRenderer {

    private const val LINE_SPACING = 24f
    private const val LINE_TOP = 72f
    private const val DOT_SPACING = 17f
    private const val GRID_SPACING = 14.17f

    fun drawPattern(
        canvas: Canvas, paper: PaperSpec, paint: Paint,
        w: Float = PageGeometry.WIDTH, h: Float = PageGeometry.HEIGHT,
    ) {
        paint.reset()
        paint.isAntiAlias = true
        when (paper.type) {
            PaperType.BLANK -> {}
            PaperType.LINED -> {
                paint.color = paper.color.lineArgb
                paint.strokeWidth = 0.6f
                var y = LINE_TOP
                while (y < h - 24f) {
                    canvas.drawLine(0f, y, w, y, paint)
                    y += LINE_SPACING
                }
            }
            PaperType.DOTTED -> {
                paint.color = paper.color.dotArgb
                paint.style = Paint.Style.FILL
                var y = DOT_SPACING
                while (y < h) {
                    var x = DOT_SPACING
                    while (x < w) {
                        canvas.drawCircle(x, y, 0.75f, paint)
                        x += DOT_SPACING
                    }
                    y += DOT_SPACING
                }
            }
            PaperType.GRID -> {
                paint.color = paper.color.lineArgb
                paint.strokeWidth = 0.4f
                var x = GRID_SPACING
                while (x < w) { canvas.drawLine(x, 0f, x, h, paint); x += GRID_SPACING }
                var y = GRID_SPACING
                while (y < h) { canvas.drawLine(0f, y, w, y, paint); y += GRID_SPACING }
            }
        }
    }
}
