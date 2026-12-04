package cl.catalina.cuaderno.ink

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.math.floor

/**
 * Feriados nacionales de Chile, calculados en el teléfono (sin internet) con las reglas de la ley:
 * fijos, Semana Santa (según la Pascua), los que se trasladan a lunes (Ley 19.668), el Día de los
 * Pueblos Indígenas (solsticio de invierno), el de las Iglesias Evangélicas y los "puentes"
 * de Fiestas Patrias. No incluye feriados regionales ni los de elecciones (se fijan cada vez).
 */
object ChileHolidays {

    private val cache = HashMap<Int, Map<LocalDate, String>>()

    /** Nombre del feriado de ese día, o null. */
    fun name(date: LocalDate): String? = of(date.year)[date]

    fun of(year: Int): Map<LocalDate, String> = synchronized(cache) {
        cache.getOrPut(year) { compute(year) }
    }

    private fun compute(y: Int): Map<LocalDate, String> {
        val m = LinkedHashMap<LocalDate, String>()
        fun add(month: Int, day: Int, name: String) { m[LocalDate.of(y, month, day)] = name }
        add(1, 1, "Año Nuevo")
        val easter = easterSunday(y)
        m[easter.minusDays(2)] = "Viernes Santo"
        m[easter.minusDays(1)] = "Sábado Santo"
        add(5, 1, "Día del Trabajo")
        add(5, 21, "Glorias Navales")
        m[juneSolstice(y)] = "Pueblos Indígenas"
        m[movedToMonday(LocalDate.of(y, 6, 29))] = "San Pedro y San Pablo"
        add(7, 16, "Virgen del Carmen")
        add(8, 15, "Asunción de la Virgen")
        val sep18 = LocalDate.of(y, 9, 18)
        // Si el 18 es martes, el lunes 17 también es feriado; si el 19 es jueves, el viernes 20.
        if (sep18.dayOfWeek == DayOfWeek.TUESDAY) add(9, 17, "Fiestas Patrias")
        add(9, 18, "Independencia Nacional")
        add(9, 19, "Glorias del Ejército")
        if (LocalDate.of(y, 9, 19).dayOfWeek == DayOfWeek.THURSDAY) add(9, 20, "Fiestas Patrias")
        m[movedToMonday(LocalDate.of(y, 10, 12))] = "Encuentro de Dos Mundos"
        // 31 de octubre: si cae martes pasa al viernes anterior; si cae miércoles, al viernes siguiente.
        val oct31 = LocalDate.of(y, 10, 31)
        val evangelical = when (oct31.dayOfWeek) {
            DayOfWeek.TUESDAY -> oct31.minusDays(4)
            DayOfWeek.WEDNESDAY -> oct31.plusDays(2)
            else -> oct31
        }
        m[evangelical] = "Iglesias Evangélicas"
        add(11, 1, "Todos los Santos")
        add(12, 8, "Inmaculada Concepción")
        add(12, 25, "Navidad")
        return m
    }

    /** Ley 19.668: martes, miércoles o jueves → lunes anterior; viernes → lunes siguiente. */
    private fun movedToMonday(d: LocalDate): LocalDate = when (d.dayOfWeek) {
        DayOfWeek.TUESDAY -> d.minusDays(1)
        DayOfWeek.WEDNESDAY -> d.minusDays(2)
        DayOfWeek.THURSDAY -> d.minusDays(3)
        DayOfWeek.FRIDAY -> d.plusDays(3)
        else -> d
    }

    /** Domingo de Pascua (algoritmo de Meeus/Jones/Butcher, calendario gregoriano). */
    private fun easterSunday(y: Int): LocalDate {
        val a = y % 19
        val b = y / 100
        val c = y % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val mm = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * mm + 114) / 31
        val day = (h + l - 7 * mm + 114) % 31 + 1
        return LocalDate.of(y, month, day)
    }

    /**
     * Día del solsticio de invierno en Chile continental (UTC−4 en junio), con la fórmula
     * aproximada de Meeus (error de pocos minutos: basta para saber si es el 20 o el 21).
     */
    private fun juneSolstice(y: Int): LocalDate {
        val t = (y - 2000) / 1000.0
        val jde = 2451716.56767 + 365241.62603 * t + 0.00325 * t * t + 0.00888 * t * t * t - 0.00030 * t * t * t * t
        // Día juliano → fecha y hora UTC (ignorando la pequeña diferencia TT−UT).
        val unixDays = jde - 2440587.5
        val seconds = floor(unixDays * 86400.0).toLong()
        val utc = LocalDateTime.ofEpochSecond(seconds, 0, ZoneOffset.UTC)
        return utc.minusHours(4).toLocalDate()
    }
}
