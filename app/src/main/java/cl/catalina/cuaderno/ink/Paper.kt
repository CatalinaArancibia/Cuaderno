package cl.catalina.cuaderno.ink

import android.graphics.Canvas
import android.graphics.Paint

/** Tipos de hoja. Se guardan por nombre en la base de datos. */
enum class PaperType(val label: String) {
    BLANK("Blanca"),
    LINED("Rayada"),
    DOTTED("Punteada"),
    GRID("Cuadriculada"),
    MUSIC("Pentagrama"),
    CORNELL("Cornell"),
    WEEKLY("Semanal"),
    // Agenda de estilo japonés (ver AgendaPaper.kt). Usan la fecha de la página.
    DAILY("Agenda: día"),
    DAILY_HOURS("Agenda: día con horas"),
    AGENDA_WEEK("Agenda: semana"),
    MONTHLY("Agenda: mes"),
    YEARLY("Agenda: índice anual");

    /** Las hojas "de página completa" (no un patrón que se repite) se ven enteras en la vista previa. */
    val fullPagePreview: Boolean get() = this == MUSIC || this == CORNELL || this == WEEKLY || isAgenda

    val isAgenda: Boolean get() = this == DAILY || this == DAILY_HOURS || this == AGENDA_WEEK || this == MONTHLY || this == YEARLY

    companion object {
        fun from(name: String?): PaperType = entries.firstOrNull { it.name == name } ?: BLANK
    }
}

/** Colores de papel, con el color de sus líneas y puntos. */
enum class PaperColor(val label: String, val argb: Int, val lineArgb: Int, val dotArgb: Int) {
    // Más marcadas que el diseño original (pedido 2026-12-05): líneas rgba(28, 28, 24, .18), puntos .42.
    WHITE("Blanco", 0xFFFFFFFF.toInt(), 0x2E1C1C18, 0x6B1C1C18),
    CREAM("Crema", 0xFFFBF6EA.toInt(), 0x2E1C1C18, 0x6B1C1C18),
    DARK("Oscuro", 0xFF2A2B2F.toInt(), 0x4AFFFFFF, 0x99FFFFFF.toInt());

    companion object {
        fun from(name: String?): PaperColor = entries.firstOrNull { it.name == name } ?: WHITE
    }
}

/**
 * Hoja de una página. [date] y [accent] solo los usan las hojas de agenda: la fecha de la página
 * y el color de acento del mes (0 = sin acento).
 */
data class PaperSpec(
    val type: PaperType = PaperType.BLANK,
    val color: PaperColor = PaperColor.WHITE,
    val date: java.time.LocalDate? = null,
    val accent: Int = 0,
)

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
            PaperType.DAILY -> AgendaRenderer.drawDaily(canvas, paper, paint, w, h, hours = false)
            PaperType.DAILY_HOURS -> AgendaRenderer.drawDaily(canvas, paper, paint, w, h, hours = true)
            PaperType.AGENDA_WEEK -> AgendaRenderer.drawWeek(canvas, paper, paint, w, h)
            PaperType.MONTHLY -> AgendaRenderer.drawMonth(canvas, paper, paint, w, h)
            PaperType.YEARLY -> AgendaRenderer.drawYear(canvas, paper, paint, w, h)
            PaperType.LINED -> {
                paint.color = paper.color.lineArgb
                paint.strokeWidth = 0.85f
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
                        canvas.drawCircle(x, y, 0.8f, paint)
                        x += DOT_SPACING
                    }
                    y += DOT_SPACING
                }
            }
            PaperType.GRID -> {
                paint.color = paper.color.lineArgb
                paint.strokeWidth = 0.7f
                var x = GRID_SPACING
                while (x < w) { canvas.drawLine(x, 0f, x, h, paint); x += GRID_SPACING }
                var y = GRID_SPACING
                while (y < h) { canvas.drawLine(0f, y, w, y, paint); y += GRID_SPACING }
            }
            PaperType.MUSIC -> drawMusic(canvas, paper, paint, w, h)
            PaperType.CORNELL -> drawCornell(canvas, paper, paint, w, h)
            PaperType.WEEKLY -> drawWeekly(canvas, paper, paint, w, h)
        }
    }

    /** Pentagramas: grupos de 5 líneas separadas 7 pt, con 30 pt entre pentagramas. */
    private fun drawMusic(canvas: Canvas, paper: PaperSpec, paint: Paint, w: Float, h: Float) {
        paint.color = paper.color.lineArgb
        paint.strokeWidth = 0.7f
        val margin = 40f
        var top = 64f
        while (top + 28f < h - 40f) {
            for (i in 0 until 5) canvas.drawLine(margin, top + i * 7f, w - margin, top + i * 7f, paint)
            canvas.drawLine(margin, top, margin, top + 28f, paint)
            canvas.drawLine(w - margin, top, w - margin, top + 28f, paint)
            top += 28f + 30f
        }
    }

    /**
     * Método Cornell: franja de título arriba, columna de "ideas clave" a la izquierda (30 %),
     * notas a la derecha (rayadas) y "resumen" abajo (20 % del alto).
     */
    private fun drawCornell(canvas: Canvas, paper: PaperSpec, paint: Paint, w: Float, h: Float) {
        val header = 90f
        val summaryTop = h * 0.8f
        val cue = w * 0.3f
        paint.color = paper.color.lineArgb
        paint.strokeWidth = 0.5f
        var y = header + LINE_SPACING
        while (y < summaryTop - 4f) { canvas.drawLine(cue, y, w, y, paint); y += LINE_SPACING }
        y = summaryTop + LINE_SPACING * 1.5f
        while (y < h - 20f) { canvas.drawLine(0f, y, w, y, paint); y += LINE_SPACING }
        paint.color = paper.color.dotArgb
        paint.strokeWidth = 1.2f
        canvas.drawLine(0f, header, w, header, paint)
        canvas.drawLine(cue, header, cue, summaryTop, paint)
        canvas.drawLine(0f, summaryTop, w, summaryTop, paint)
        label(canvas, paint, paper, "Ideas clave", 12f, header + 14f)
        label(canvas, paint, paper, "Notas", cue + 10f, header + 14f)
        label(canvas, paint, paper, "Resumen", 12f, summaryTop + 14f)
    }

    /** Planificador semanal: 7 días y un cuadro de notas en dos columnas. */
    private fun drawWeekly(canvas: Canvas, paper: PaperSpec, paint: Paint, w: Float, h: Float) {
        val m = 32f
        val top = 70f
        val bottom = h - m
        val mid = w / 2f
        val rowH = (bottom - top) / 4f
        paint.color = paper.color.dotArgb
        paint.strokeWidth = 1f
        paint.style = Paint.Style.STROKE
        label(canvas, paint, paper, "Semana del ____________", m, top - 22f, 13f)
        val days = listOf("Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo", "Notas")
        for (i in 0 until 8) {
            val col = i / 4
            val row = i % 4
            val left = if (col == 0) m else mid + 6f
            val right = if (col == 0) mid - 6f else w - m
            val t = top + row * rowH
            paint.color = paper.color.dotArgb
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1f
            canvas.drawRoundRect(left, t + 4f, right, t + rowH - 4f, 6f, 6f, paint)
            // Renglones suaves dentro de cada día.
            paint.color = paper.color.lineArgb
            paint.strokeWidth = 0.5f
            var y = t + 4f + 40f
            while (y < t + rowH - 10f) { canvas.drawLine(left + 8f, y, right - 8f, y, paint); y += 20f }
            label(canvas, paint, paper, days[i], left + 10f, t + 22f)
        }
    }

    private fun label(canvas: Canvas, paint: Paint, paper: PaperSpec, text: String, x: Float, y: Float, size: Float = 10f) {
        val oldStyle = paint.style
        paint.style = Paint.Style.FILL
        paint.color = paper.color.dotArgb
        paint.textSize = size
        paint.isFakeBoldText = true
        canvas.drawText(text, x, y, paint)
        paint.isFakeBoldText = false
        paint.style = oldStyle
    }
}
