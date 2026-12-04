package cl.catalina.cuaderno.ink

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.IsoFields
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Hojas de agenda de estilo japonés (diseño propio): diaria (con o sin columna de horas),
 * semana a dos columnas, mes y año. Se dibujan en coordenadas de página (puntos) a partir de
 * la fecha de la página ([PaperSpec.date]); sin fecha muestran los espacios en blanco.
 *
 * [AgendaLayout] tiene la geometría compartida con la navegación (tocar un día del mes lleva
 * a su página diaria, etc.), así el dibujo y los toques siempre coinciden.
 */
object AgendaLayout {
    /** Cuadrícula fina de 3,7 mm. */
    const val GRID = 10.488f
    const val MARGIN = 28f

    val locale: Locale = Locale("es", "CL")

    fun monthName(month: Int): String =
        java.time.Month.of(month).getDisplayName(TextStyle.FULL_STANDALONE, locale).replaceFirstChar { it.uppercase(locale) }

    fun monthShort(month: Int): String =
        java.time.Month.of(month).getDisplayName(TextStyle.SHORT_STANDALONE, locale).trimEnd('.').uppercase(locale)

    fun weekdayShort(d: DayOfWeek): String = d.getDisplayName(TextStyle.SHORT_STANDALONE, locale).trimEnd('.').lowercase(locale)

    /** Acentos de color por mes (tintas suaves, enero a diciembre). */
    val monthAccents = intArrayOf(
        0xFF5B7DB1.toInt(), 0xFFB5648A.toInt(), 0xFF6B9A6B.toInt(), 0xFFC58B3C.toInt(),
        0xFF8A6BB5.toInt(), 0xFF4F8C8C.toInt(), 0xFFC06A50.toInt(), 0xFFA08A3C.toInt(),
        0xFF5E8F5E.toInt(), 0xFFB5734A.toInt(), 0xFF7A6F9E.toInt(), 0xFFA0524F.toInt(),
    )

    // ---------------------------------------------------------------- enlace "‹ Mes"

    /** Zona del enlace de vuelta al mes (arriba a la derecha) en las páginas diaria y semanal. */
    fun backLinkRect(w: Float): RectF = RectF(w - MARGIN - 110f, 22f, w - MARGIN + 4f, 50f)

    // ---------------------------------------------------------------- mes

    class MonthGrid(val left: Float, val top: Float, val cellW: Float, val cellH: Float, val rows: Int, val first: LocalDate)

    /** Casillas del mes: semanas de lunes a domingo; [MonthGrid.first] = lunes de la primera fila. */
    fun monthGrid(w: Float, h: Float, date: LocalDate): MonthGrid {
        val first = date.withDayOfMonth(1)
        val offset = first.dayOfWeek.value - 1
        val rows = (offset + first.lengthOfMonth() + 6) / 7
        val top = 104f
        val bottom = h - 36f
        return MonthGrid(MARGIN, top, (w - 2 * MARGIN) / 7f, (bottom - top) / rows, rows, first.minusDays(offset.toLong()))
    }

    /** Día del mes que está en (x, y), o null si no hay un día de ese mes ahí. */
    fun monthDayAt(w: Float, h: Float, date: LocalDate, x: Float, y: Float): LocalDate? {
        val g = monthGrid(w, h, date)
        val col = ((x - g.left) / g.cellW).toInt()
        val row = ((y - g.top) / g.cellH).toInt()
        if (x < g.left || y < g.top || col !in 0..6 || row !in 0 until g.rows) return null
        val d = g.first.plusDays((row * 7 + col).toLong())
        return if (d.month == date.month) d else null
    }

    // ---------------------------------------------------------------- semana

    /** Recuadros de la semana: lun–mié a la izquierda; jue, vie, sáb | dom y notas a la derecha. */
    fun weekBoxes(w: Float, h: Float): List<RectF> {
        val top = 88f
        val bottom = h - 28f
        val gap = 10f
        val colW = (w - 2 * MARGIN - gap) / 2f
        val l = MARGIN
        val r = MARGIN + colW + gap
        val lh = (bottom - top) / 3f
        val rh = (bottom - top) / 4f
        return listOf(
            RectF(l, top, l + colW, top + lh),
            RectF(l, top + lh, l + colW, top + 2 * lh),
            RectF(l, top + 2 * lh, l + colW, bottom),
            RectF(r, top, r + colW, top + rh),
            RectF(r, top + rh, r + colW, top + 2 * rh),
            RectF(r, top + 2 * rh, r + colW / 2f, top + 3 * rh),
            RectF(r + colW / 2f, top + 2 * rh, r + colW, top + 3 * rh),
            RectF(r, top + 3 * rh, r + colW, bottom), // notas
        )
    }

    /** Día de la semana cuyo encabezado (franja superior del recuadro) está en (x, y). */
    fun weekDayAt(w: Float, h: Float, monday: LocalDate, x: Float, y: Float): LocalDate? {
        val boxes = weekBoxes(w, h)
        for (i in 0 until 7) {
            val b = boxes[i]
            if (x in b.left..b.right && y in b.top..(b.top + 20f)) return monday.plusDays(i.toLong())
        }
        return null
    }

    // ---------------------------------------------------------------- año

    class YearGrid(val left: Float, val headerTop: Float, val top: Float, val dayCol: Float, val colW: Float, val rowH: Float)

    fun yearGrid(w: Float, h: Float): YearGrid {
        val dayCol = 16f
        val top = 116f
        return YearGrid(MARGIN, 98f, top, dayCol, (w - 2 * MARGIN - dayCol) / 12f, (h - 28f - top) / 31f)
    }

    /** En el índice anual: (mes, día) tocado; día 0 = encabezado del mes. null = fuera. */
    fun yearCellAt(w: Float, h: Float, x: Float, y: Float): Pair<Int, Int>? {
        val g = yearGrid(w, h)
        val col = ((x - g.left - g.dayCol) / g.colW).toInt()
        if (x < g.left + g.dayCol || col !in 0..11) return null
        if (y in g.headerTop..g.top) return (col + 1) to 0
        val row = ((y - g.top) / g.rowH).toInt()
        if (y < g.top || row !in 0..30) return null
        return (col + 1) to (row + 1)
    }
}

/** Dibujo de las hojas de agenda. Lo llama [PaperRenderer.drawPattern]. */
internal object AgendaRenderer {

    private val L = AgendaLayout
    private const val TERRACOTTA = 0xFFB84A32.toInt()

    private class Inks(val strong: Int, val muted: Int, val faint: Int, val box: Int, val grid: Int, val holiday: Int, val weekend: Int)

    private fun inks(paper: PaperSpec): Inks {
        val dark = paper.color == PaperColor.DARK
        return if (dark) Inks(
            strong = 0xDDFFFFFF.toInt(), muted = 0x99FFFFFF.toInt(), faint = 0x55FFFFFF,
            box = 0x40FFFFFF, grid = 0x1CFFFFFF, holiday = 0x33E88B71, weekend = 0xFFE8A08C.toInt(),
        ) else Inks(
            strong = 0xE01C1C18.toInt(), muted = 0x991C1C18.toInt(), faint = 0x5C1C1C18,
            box = 0x2E1C1C18, grid = paper.color.lineArgb, holiday = 0x14B84A32, weekend = 0xCCB84A32.toInt(),
        )
    }

    private fun text(paint: Paint, size: Float, color: Int, weight: Int = 400, align: Paint.Align = Paint.Align.LEFT) {
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.typeface = FontCatalog.uiTypeface()
        paint.fontVariationSettings = "'wght' $weight"
        paint.textSize = size
        paint.color = color
        paint.textAlign = align
    }

    private fun stroke(paint: Paint, color: Int, width: Float) {
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.color = color
        paint.strokeWidth = width
    }

    private fun fill(paint: Paint, color: Int) {
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.color = color
    }

    /** Cuadrícula fina de 3,7 mm dentro del rectángulo. */
    private fun grid(c: Canvas, p: Paint, ink: Inks, l: Float, t: Float, r: Float, b: Float) {
        stroke(p, ink.grid, 0.5f)
        var x = l
        while (x <= r + 0.1f) { c.drawLine(x, t, x, b, p); x += L.GRID }
        var y = t
        while (y <= b + 0.1f) { c.drawLine(l, y, r, y, p); y += L.GRID }
    }

    private fun accentOr(paper: PaperSpec, ink: Inks) = if (paper.accent != 0) paper.accent else ink.strong

    private fun ellipsize(p: Paint, s: String, max: Float): String {
        if (p.measureText(s) <= max) return s
        var t = s
        while (t.length > 1 && p.measureText("$t…") > max) t = t.dropLast(1)
        return "$t…"
    }

    /** "‹ Diciembre" arriba a la derecha (enlace de vuelta al mes). */
    private fun backLink(c: Canvas, p: Paint, ink: Inks, w: Float, date: LocalDate) {
        text(p, 9f, ink.muted, 500, Paint.Align.RIGHT)
        c.drawText("‹ " + L.monthName(date.monthValue), w - L.MARGIN, 40f, p)
    }

    // ---------------------------------------------------------------- diaria

    fun drawDaily(c: Canvas, paper: PaperSpec, p: Paint, w: Float, h: Float, hours: Boolean) {
        val ink = inks(paper)
        val m = L.MARGIN
        val top = 104f
        val bottom = h - 28f
        // Ajusta el borde inferior a la cuadrícula para que no quede una fila cortada.
        val rows = ((bottom - top) / L.GRID).toInt()
        val gb = top + rows * L.GRID
        val cols = ((w - 2 * m) / L.GRID).toInt()
        val gr = m + cols * L.GRID
        grid(c, p, ink, m, top, gr, gb)

        val date = paper.date
        val accent = accentOr(paper, ink)
        if (date != null) {
            val dayText = date.dayOfMonth.toString()
            text(p, 46f, accent, 600)
            c.drawText(dayText, m + 2f, 80f, p)
            val x = m + 2f + p.measureText(dayText) + 12f
            text(p, 15f, ink.strong, 600)
            c.drawText("${L.monthName(date.monthValue)} ${date.year}", x, 58f, p)
            val weekday = date.dayOfWeek.getDisplayName(TextStyle.FULL, L.locale)
            val weekend = date.dayOfWeek == DayOfWeek.SUNDAY
            val holiday = ChileHolidays.name(date)
            text(p, 12f, if (weekend || holiday != null) ink.weekend else ink.muted, 500)
            c.drawText(weekday, x, 76f, p)
            if (holiday != null) {
                val wx = x + p.measureText(weekday) + 8f
                text(p, 9f, ink.weekend, 500)
                c.drawText("· $holiday", wx, 76f, p)
            }
            backLink(c, p, ink, w, date)
        } else {
            // Sin fecha: espacio para escribirla.
            stroke(p, ink.box, 0.7f)
            c.drawLine(m, 80f, m + 150f, 80f, p)
            text(p, 7f, ink.faint, 500)
            c.drawText("FECHA", m, 90f, p)
        }
        // Frase del día: una línea pequeña a la derecha.
        val fx = w * 0.52f
        text(p, 7f, ink.faint, 500)
        c.drawText("FRASE DEL DÍA", fx, 70f, p)
        stroke(p, ink.box, 0.6f)
        c.drawLine(fx, 84f, w - m, 84f, p)
        // Línea de acento bajo el encabezado.
        stroke(p, if (paper.accent != 0) (paper.accent and 0xFFFFFF) or 0x99000000.toInt() else ink.box, 1.2f)
        c.drawLine(m, 96f, w - m, 96f, p)

        if (hours) {
            // Columna de horas tenue (6:00 a 24:00), alineada a la cuadrícula.
            val colR = m + 2 * L.GRID
            stroke(p, ink.box, 0.6f)
            c.drawLine(colR, top, colR, gb, p)
            text(p, 7f, ink.faint, 500, Paint.Align.RIGHT)
            val span = gb - top - L.GRID
            for (i in 0..18) {
                val y = top + L.GRID / 2f + ((i * span / 18f) / L.GRID).roundToInt() * L.GRID
                c.drawText("${6 + i}", colR - 3f, y + 2.5f, p)
            }
        }
    }

    // ---------------------------------------------------------------- semana

    fun drawWeek(c: Canvas, paper: PaperSpec, p: Paint, w: Float, h: Float) {
        val ink = inks(paper)
        val m = L.MARGIN
        val boxes = L.weekBoxes(w, h)
        for (b in boxes) grid(c, p, ink, b.left, b.top, b.right, b.bottom)
        stroke(p, ink.box, 0.7f)
        for (b in boxes) c.drawRect(b, p)

        val monday = paper.date?.let { it.minusDays((it.dayOfWeek.value - 1).toLong()) }
        val accent = accentOr(paper, ink)
        if (monday != null) {
            val sunday = monday.plusDays(6)
            val title = if (monday.month == sunday.month) {
                "${monday.dayOfMonth} – ${sunday.dayOfMonth} de ${L.monthName(monday.monthValue).lowercase(L.locale)} ${sunday.year}"
            } else {
                "${monday.dayOfMonth} ${L.monthShort(monday.monthValue).lowercase(L.locale)} – ${sunday.dayOfMonth} ${L.monthShort(sunday.monthValue).lowercase(L.locale)} ${sunday.year}"
            }
            text(p, 18f, accent, 600)
            c.drawText(title, m, 62f, p)
            text(p, 9f, ink.muted, 500)
            c.drawText("Semana ${monday.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)}", m, 78f, p)
            backLink(c, p, ink, w, monday)
        } else {
            text(p, 18f, ink.strong, 600)
            c.drawText("Semana", m, 62f, p)
        }
        for (i in 0 until 7) {
            val b = boxes[i]
            val d = monday?.plusDays(i.toLong())
            val dow = DayOfWeek.of(i + 1)
            val holiday = d?.let { ChileHolidays.name(it) }
            val red = dow == DayOfWeek.SUNDAY || holiday != null
            text(p, 9f, if (red) ink.weekend else ink.strong, 600)
            val label = L.weekdayShort(dow) + (d?.let { " ${it.dayOfMonth}" } ?: "")
            c.drawText(label, b.left + 5f, b.top + 13f, p)
            if (holiday != null) {
                val x = b.left + 5f + p.measureText(label) + 6f
                text(p, 7f, ink.weekend, 500)
                c.drawText(ellipsize(p, holiday, b.right - x - 4f), x, b.top + 13f, p)
            }
        }
        text(p, 9f, ink.muted, 600)
        c.drawText("notas", boxes[7].left + 5f, boxes[7].top + 13f, p)
    }

    // ---------------------------------------------------------------- mes

    fun drawMonth(c: Canvas, paper: PaperSpec, p: Paint, w: Float, h: Float) {
        val ink = inks(paper)
        val m = L.MARGIN
        val date = paper.date ?: LocalDate.now()
        val hasDate = paper.date != null
        val g = L.monthGrid(w, h, date)
        val accent = accentOr(paper, ink)

        if (hasDate) {
            val name = L.monthName(date.monthValue)
            text(p, 30f, accent, 600)
            c.drawText(name, m, 70f, p)
            val x = m + p.measureText(name) + 10f
            text(p, 15f, ink.muted, 500)
            c.drawText(date.year.toString(), x, 70f, p)
        } else {
            text(p, 30f, ink.strong, 600)
            c.drawText("Mes", m, 70f, p)
        }
        // Nombres de los días (lunes a domingo).
        for (i in 0 until 7) {
            val dow = DayOfWeek.of(i + 1)
            text(p, 8f, if (dow == DayOfWeek.SUNDAY) ink.weekend else ink.muted, 600, Paint.Align.CENTER)
            c.drawText(L.weekdayShort(dow).uppercase(L.locale), g.left + (i + 0.5f) * g.cellW, g.top - 8f, p)
        }
        for (row in 0 until g.rows) for (col in 0 until 7) {
            val d = g.first.plusDays((row * 7 + col).toLong())
            val l = g.left + col * g.cellW
            val t = g.top + row * g.cellH
            val inMonth = d.month == date.month
            val holiday = if (hasDate && inMonth) ChileHolidays.name(d) else null
            if (holiday != null) {
                fill(p, ink.holiday)
                c.drawRect(l, t, l + g.cellW, t + g.cellH, p)
            }
            if (!hasDate) continue
            val red = d.dayOfWeek == DayOfWeek.SUNDAY || holiday != null
            text(p, 10f, when { !inMonth -> ink.faint; red -> ink.weekend; else -> ink.strong }, 600)
            c.drawText(d.dayOfMonth.toString(), l + 5f, t + 14f, p)
            if (holiday != null) {
                text(p, 6.5f, ink.weekend, 500)
                c.drawText(ellipsize(p, holiday, g.cellW - 8f), l + 5f, t + 24f, p)
            }
        }
        stroke(p, ink.box, 0.7f)
        for (row in 0..g.rows) c.drawLine(g.left, g.top + row * g.cellH, g.left + 7 * g.cellW, g.top + row * g.cellH, p)
        for (col in 0..7) c.drawLine(g.left + col * g.cellW, g.top, g.left + col * g.cellW, g.top + g.rows * g.cellH, p)
    }

    // ---------------------------------------------------------------- año

    fun drawYear(c: Canvas, paper: PaperSpec, p: Paint, w: Float, h: Float) {
        val ink = inks(paper)
        val m = L.MARGIN
        val year = paper.date?.year
        val g = L.yearGrid(w, h)

        text(p, 30f, ink.strong, 600)
        val title = year?.toString() ?: "Año"
        c.drawText(title, m, 66f, p)
        val titleW = p.measureText(title)
        text(p, 11f, ink.muted, 500)
        c.drawText("Índice anual", m + titleW + 10f, 66f, p)

        for (month in 1..12) {
            val x = g.left + g.dayCol + (month - 1) * g.colW
            val color = if (paper.accent != 0) L.monthAccents[month - 1] else ink.muted
            text(p, 8f, color, 600, Paint.Align.CENTER)
            c.drawText(L.monthShort(month), x + g.colW / 2f, g.top - 6f, p)
            if (year == null) continue
            val len = LocalDate.of(year, month, 1).lengthOfMonth()
            for (day in 1..31) {
                val t = g.top + (day - 1) * g.rowH
                if (day > len) {
                    fill(p, ink.grid)
                    c.drawRect(x, t, x + g.colW, t + g.rowH, p)
                    continue
                }
                val d = LocalDate.of(year, month, day)
                val holiday = ChileHolidays.name(d) != null
                if (holiday || d.dayOfWeek == DayOfWeek.SUNDAY) {
                    fill(p, if (holiday) ink.holiday else (ink.holiday and 0xFFFFFF) or 0x08000000)
                    c.drawRect(x, t, x + g.colW, t + g.rowH, p)
                }
                text(p, 5f, if (holiday || d.dayOfWeek == DayOfWeek.SUNDAY) ink.weekend else ink.faint, 500)
                c.drawText(L.weekdayShort(d.dayOfWeek).take(1).uppercase(L.locale), x + 2f, t + g.rowH / 2f + 2f, p)
            }
        }
        text(p, 7f, ink.muted, 500, Paint.Align.RIGHT)
        for (day in 1..31) c.drawText("$day", g.left + g.dayCol - 3f, g.top + (day - 0.5f) * g.rowH + 2.5f, p)

        // Renglones (uno por día) y columnas de los meses.
        stroke(p, ink.grid, 0.5f)
        for (day in 0..31) c.drawLine(g.left, g.top + day * g.rowH, g.left + g.dayCol + 12 * g.colW, g.top + day * g.rowH, p)
        stroke(p, ink.box, 0.7f)
        for (col in 0..12) {
            val x = g.left + g.dayCol + col * g.colW
            c.drawLine(x, g.headerTop, x, g.top + 31 * g.rowH, p)
        }
        c.drawLine(g.left + g.dayCol, g.top, g.left + g.dayCol + 12 * g.colW, g.top, p)
    }

    /** Color usado por la cinta de marcadores de la agenda cuando no hay acentos. */
    const val BOOKMARK_COLOR = TERRACOTTA
}
