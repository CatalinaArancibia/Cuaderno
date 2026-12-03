package cl.catalina.cuaderno.ink.model

import android.graphics.RectF

/**
 * Un punto de un trazo, en coordenadas de PÁGINA (ver [cl.catalina.cuaderno.ink.PageGeometry]),
 * no de pantalla. Así el trazo no cambia al hacer zoom o rotar la tablet.
 *
 * @param pressure presión normalizada 0..1.
 * @param timeMs milisegundos desde el inicio del trazo (lo usará ML Kit para reconocer escritura).
 * @param tilt inclinación del lápiz en radianes (0 = perpendicular a la pantalla), 0 si no se reporta.
 * @param orientation orientación del lápiz en radianes, 0 si no se reporta.
 */
data class StrokePoint(
    val x: Float,
    val y: Float,
    val pressure: Float,
    val timeMs: Long,
    val tilt: Float,
    val orientation: Float,
)

/** Herramientas de escritura. En la Fase 2 se agregan pluma, lápiz y destacador. */
enum class InkTool { BALLPOINT }

/**
 * Un trazo terminado. Es inmutable: deshacer, borrar o mover crean listas nuevas.
 * Es una clase normal (no data class) a propósito: la vista compara trazos por identidad,
 * lo que es instantáneo aunque el trazo tenga miles de puntos.
 */
class Stroke(
    val tool: InkTool,
    val color: Int,
    /** Grosor base en unidades de página (puntos tipográficos). */
    val baseWidth: Float,
    val points: List<StrokePoint>,
) {
    /** Rectángulo que contiene el trazo (útil luego para borrar y seleccionar rápido). */
    val bounds: RectF by lazy {
        val r = RectF(points.first().x, points.first().y, points.first().x, points.first().y)
        for (p in points) r.union(p.x, p.y)
        r.inset(-baseWidth, -baseWidth)
        r
    }
}
