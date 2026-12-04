package cl.catalina.cuaderno.data

import cl.catalina.cuaderno.data.db.PageEntity
import cl.catalina.cuaderno.ink.AgendaLayout
import cl.catalina.cuaderno.ink.PaperType
import java.time.DayOfWeek
import java.time.LocalDate

/** Opciones de "Nuevo cuaderno → Agenda". La agenda cubre 12 meses desde [startMonth] de [year]. */
data class AgendaOptions(
    val year: Int,
    val startMonth: Int,
    val yearly: Boolean = true,
    val monthly: Boolean = true,
    val weekly: Boolean = true,
    val daily: Boolean = true,
    /** Páginas diarias con la columna de horas (6:00 a 24:00). */
    val hours: Boolean = true,
    /** Un color de acento distinto por mes. */
    val accents: Boolean = true,
    val months: Int = 12,
) {
    val anySection: Boolean get() = yearly || monthly || weekly || daily
}

/**
 * Genera las páginas de una agenda, en este orden:
 *  1. índice anual (uno por cada año que toque la agenda),
 *  2. por cada mes: la página del mes, sus semanas (las que empiezan ese lunes en el mes; el
 *     primer mes incluye la semana de su día 1) y sus días.
 * La primera página de cada mes lleva un marcador con el nombre del mes.
 */
object AgendaGenerator {

    private const val BOOKMARK_COLOR = 0xFFB84A32.toInt()

    fun pages(notebookId: Long, o: AgendaOptions, now: Long): List<PageEntity> {
        val start = LocalDate.of(o.year, o.startMonth, 1)
        val end = start.plusMonths(o.months.toLong()) // exclusivo
        val out = ArrayList<PageEntity>()
        fun add(type: PaperType, date: LocalDate, accent: Int, bookmark: String? = null, bookmarkColor: Int? = null) {
            out += PageEntity(
                notebookId = notebookId,
                position = out.size,
                paperType = type.name,
                agendaDate = date.toEpochDay(),
                agendaAccent = accent,
                bookmarkName = bookmark,
                bookmarkColor = bookmarkColor,
                updatedAt = now,
            )
        }
        fun accentOf(d: LocalDate) = if (o.accents) AgendaLayout.monthAccents[d.monthValue - 1] else 0

        if (o.yearly) {
            var y = start.year
            while (y <= end.minusDays(1).year) {
                add(PaperType.YEARLY, LocalDate.of(y, 1, 1), if (o.accents) AgendaLayout.monthAccents[0] else 0, "Año $y", BOOKMARK_COLOR)
                y++
            }
        }
        var month = start
        while (month.isBefore(end)) {
            val accent = accentOf(month)
            val name = AgendaLayout.monthName(month.monthValue) + if (month.monthValue == 1 || month == start) " ${month.year}" else ""
            val color = if (accent != 0) accent else BOOKMARK_COLOR
            var bookmarkPending = true
            fun bookmark(): Pair<String?, Int?> =
                if (bookmarkPending) { bookmarkPending = false; name to color } else null to null

            if (o.monthly) {
                val (b, c) = bookmark()
                add(PaperType.MONTHLY, month, accent, b, c)
            }
            if (o.weekly) {
                val nextMonth = month.plusMonths(1)
                var monday = month.with(DayOfWeek.MONDAY)
                if (monday.isBefore(month) && month != start) monday = monday.plusWeeks(1)
                while (monday.isBefore(nextMonth)) {
                    val (b, c) = bookmark()
                    add(PaperType.AGENDA_WEEK, monday, accent, b, c)
                    monday = monday.plusWeeks(1)
                }
            }
            if (o.daily) {
                val type = if (o.hours) PaperType.DAILY_HOURS else PaperType.DAILY
                var day = month
                while (day.month == month.month) {
                    val (b, c) = bookmark()
                    add(type, day, accent, b, c)
                    day = day.plusDays(1)
                }
            }
            month = month.plusMonths(1)
        }
        return out
    }
}
