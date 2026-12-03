package cl.catalina.cuaderno.data

import java.util.concurrent.atomic.AtomicLong

/**
 * Genera ids únicos y SIEMPRE crecientes para los elementos de las páginas
 * (microsegundos desde 1970, y nunca menos que el último entregado).
 *
 * Que sean crecientes es importante: el orden de dibujo de una página es el orden de sus ids.
 * Así, al deshacer un borrado, el trazo vuelve exactamente a su capa original.
 */
object Ids {
    private val last = AtomicLong(0)

    fun next(): Long {
        while (true) {
            val prev = last.get()
            val candidate = maxOf(System.currentTimeMillis() * 1000, prev + 1)
            if (last.compareAndSet(prev, candidate)) return candidate
        }
    }

    /** Protege contra un reloj atrasado: los próximos ids serán mayores que [id]. */
    fun ensureAbove(id: Long) {
        while (true) {
            val prev = last.get()
            if (prev >= id || last.compareAndSet(prev, id)) return
        }
    }
}
