package cl.catalina.cuaderno.ink.model

import android.graphics.RectF
import cl.catalina.cuaderno.data.Ids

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

/** Herramientas de escritura. */
enum class InkTool { BALLPOINT, FOUNTAIN, PENCIL, HIGHLIGHTER }

/**
 * Cómo se ve un trazo: herramienta, color, grosor base (en puntos de página) y, para la pluma,
 * el ángulo de la punta biselada en grados (0° = horizontal, 90° = vertical).
 */
data class StrokeStyle(
    val tool: InkTool,
    val color: Int,
    val width: Float,
    val nibAngleDeg: Float = 40f,
)

/**
 * Un trazo terminado. Es inmutable: deshacer, borrar o mover crean listas nuevas.
 * Es una clase normal (no data class) a propósito: la vista compara trazos por identidad,
 * lo que es instantáneo aunque el trazo tenga miles de puntos.
 */
class Stroke(
    val style: StrokeStyle,
    val points: List<StrokePoint>,
    /** Id único y creciente (ver [Ids]); también define el orden de dibujo en la página. */
    override val id: Long = Ids.next(),
) : PageElement {
    override val underInk: Boolean get() = style.tool == InkTool.HIGHLIGHTER

    /** Rectángulo que contiene el trazo (útil para borrar y seleccionar rápido). */
    override val bounds: RectF by lazy {
        val r = RectF(points.first().x, points.first().y, points.first().x, points.first().y)
        for (p in points) r.union(p.x, p.y)
        r.inset(-style.width, -style.width)
        r
    }
}
