package cl.catalina.cuaderno.editor

import cl.catalina.cuaderno.ink.model.StickyNoteElement
import android.graphics.RectF
import cl.catalina.cuaderno.ink.model.ImageElement
import cl.catalina.cuaderno.ink.model.PageElement
import cl.catalina.cuaderno.ink.model.ShapeElement
import cl.catalina.cuaderno.ink.model.Stroke
import cl.catalina.cuaderno.ink.model.TextElement
import cl.catalina.cuaderno.ink.model.TapeElement
import cl.catalina.cuaderno.ink.model.LinkElement
import kotlin.math.max
import kotlin.math.min

/**
 * Cálculos geométricos para borrar y seleccionar. Todo en coordenadas de página.
 * Funciones puras (sin Android salvo RectF), así se pueden probar con pruebas unitarias.
 */
object Geometry {

    /** Distancia² del punto (px,py) al segmento a–b. */
    fun pointSegmentDistSq(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        var t = if (len2 == 0f) 0f else ((px - ax) * dx + (py - ay) * dy) / len2
        t = t.coerceIn(0f, 1f)
        val cx = ax + t * dx - px
        val cy = ay + t * dy - py
        return cx * cx + cy * cy
    }

    private fun cross(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float) =
        (bx - ax) * (cy - ay) - (by - ay) * (cx - ax)

    /** ¿Se cruzan los segmentos a–b y c–d? */
    fun segmentsIntersect(
        ax: Float, ay: Float, bx: Float, by: Float,
        cx: Float, cy: Float, dx: Float, dy: Float,
    ): Boolean {
        val d1 = cross(cx, cy, dx, dy, ax, ay)
        val d2 = cross(cx, cy, dx, dy, bx, by)
        val d3 = cross(ax, ay, bx, by, cx, cy)
        val d4 = cross(ax, ay, bx, by, dx, dy)
        return ((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0))
    }

    /** Distancia² mínima entre los segmentos a–b y c–d. */
    fun segmentSegmentDistSq(
        ax: Float, ay: Float, bx: Float, by: Float,
        cx: Float, cy: Float, dx: Float, dy: Float,
    ): Float {
        if (segmentsIntersect(ax, ay, bx, by, cx, cy, dx, dy)) return 0f
        return min(
            min(pointSegmentDistSq(ax, ay, cx, cy, dx, dy), pointSegmentDistSq(bx, by, cx, cy, dx, dy)),
            min(pointSegmentDistSq(cx, cy, ax, ay, bx, by), pointSegmentDistSq(dx, dy, ax, ay, bx, by)),
        )
    }

    /**
     * ¿El círculo de radio [r] que se movió de (x0,y0) a (x1,y1) toca el trazo?
     * Se considera el recorrido completo (no solo la posición final), así un movimiento rápido
     * del borrador no "salta" trazos finos.
     */
    fun strokeHitBySweptCircle(stroke: Stroke, x0: Float, y0: Float, x1: Float, y1: Float, r: Float): Boolean {
        val reach = r + stroke.style.width * 0.6f
        val b = stroke.bounds
        if (max(x0, x1) + reach < b.left || min(x0, x1) - reach > b.right ||
            max(y0, y1) + reach < b.top || min(y0, y1) - reach > b.bottom
        ) return false
        val reach2 = reach * reach
        val pts = stroke.points
        if (pts.size == 1) return pointSegmentDistSq(pts[0].x, pts[0].y, x0, y0, x1, y1) <= reach2
        for (i in 1 until pts.size) {
            val a = pts[i - 1]
            val c = pts[i]
            if (segmentSegmentDistSq(a.x, a.y, c.x, c.y, x0, y0, x1, y1) <= reach2) return true
        }
        return false
    }

    /** Versión para cualquier elemento de página. */
    fun elementHitBySweptCircle(e: PageElement, x0: Float, y0: Float, x1: Float, y1: Float, r: Float): Boolean =
        when (e) {
            is Stroke -> strokeHitBySweptCircle(e, x0, y0, x1, y1, r)
            is ShapeElement -> shapeHitBySweptCircle(e, x0, y0, x1, y1, r)
            is TextElement -> boxHitBySweptCircle(e.bounds, e.corners, x0, y0, x1, y1, r)
            is ImageElement -> boxHitBySweptCircle(e.bounds, e.corners, x0, y0, x1, y1, r)
            is TapeElement -> boxHitBySweptCircle(e.bounds, e.corners, x0, y0, x1, y1, r)
            is LinkElement -> boxHitBySweptCircle(e.bounds, e.corners, x0, y0, x1, y1, r)
            is StickyNoteElement -> boxHitBySweptCircle(e.bounds, e.corners, x0, y0, x1, y1, r)
        }

    /** Texto o imagen: se borra si el recorrido toca o entra en su recuadro (girado). */
    private fun boxHitBySweptCircle(
        b: RectF, k: FloatArray, x0: Float, y0: Float, x1: Float, y1: Float, r: Float,
    ): Boolean {
        if (max(x0, x1) + r < b.left || min(x0, x1) - r > b.right ||
            max(y0, y1) + r < b.top || min(y0, y1) - r > b.bottom
        ) return false
        if (pointInPolygon(x0, y0, k) || pointInPolygon(x1, y1, k)) return true
        val r2 = r * r
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            if (segmentSegmentDistSq(k[2 * i], k[2 * i + 1], k[2 * j], k[2 * j + 1], x0, y0, x1, y1) <= r2) return true
        }
        return false
    }

    /** ¿El punto (en página) toca el bloque de texto? */
    fun textContains(t: TextElement, x: Float, y: Float): Boolean = pointInPolygon(x, y, t.corners)

    /** ¿El punto (en página) toca la cinta? */
    fun tapeContains(t: TapeElement, x: Float, y: Float): Boolean = pointInPolygon(x, y, t.corners)

    /** ¿El punto (en página) toca la imagen? */
    fun imageContains(i: ImageElement, x: Float, y: Float): Boolean = pointInPolygon(x, y, i.corners)

    fun stickyContains(n: StickyNoteElement, x: Float, y: Float): Boolean = pointInPolygon(x, y, n.corners)

    private fun shapeHitBySweptCircle(s: ShapeElement, x0: Float, y0: Float, x1: Float, y1: Float, r: Float): Boolean {
        val b = s.bounds
        if (max(x0, x1) + r < b.left || min(x0, x1) - r > b.right ||
            max(y0, y1) + r < b.top || min(y0, y1) - r > b.bottom
        ) return false
        val reach = r + s.width / 2f
        val reach2 = reach * reach
        val g = s.segments
        var i = 0
        while (i < g.size) {
            if (segmentSegmentDistSq(g[i], g[i + 1], g[i + 2], g[i + 3], x0, y0, x1, y1) <= reach2) return true
            i += 4
        }
        return false
    }

    fun elementInsideLasso(e: PageElement, poly: FloatArray, polyBounds: RectF, minFraction: Float = 0.6f): Boolean =
        when (e) {
            is Stroke -> strokeInsideLasso(e, poly, polyBounds, minFraction)
            is ShapeElement -> {
                if (!RectF.intersects(e.bounds, polyBounds)) false
                else {
                    val g = e.segments
                    var inside = 0
                    var total = 0
                    var i = 0
                    while (i < g.size) {
                        total += 2
                        if (pointInPolygon(g[i], g[i + 1], poly)) inside++
                        if (pointInPolygon(g[i + 2], g[i + 3], poly)) inside++
                        i += 4
                    }
                    inside >= total * minFraction
                }
            }
            is TextElement -> boxInsideLasso(e.bounds, e.corners, poly, polyBounds, minFraction)
            is ImageElement -> boxInsideLasso(e.bounds, e.corners, poly, polyBounds, minFraction)
            is TapeElement -> boxInsideLasso(e.bounds, e.corners, poly, polyBounds, minFraction)
            is LinkElement -> boxInsideLasso(e.bounds, e.corners, poly, polyBounds, minFraction)
            is StickyNoteElement -> boxInsideLasso(e.bounds, e.corners, poly, polyBounds, minFraction)
        }

    /** Recuadro (texto o imagen) dentro del lazo: se miran las 4 esquinas y el centro. */
    private fun boxInsideLasso(b: RectF, k: FloatArray, poly: FloatArray, polyBounds: RectF, minFraction: Float): Boolean {
        if (!RectF.intersects(b, polyBounds)) return false
        var inside = 0
        for (i in 0 until 4) if (pointInPolygon(k[2 * i], k[2 * i + 1], poly)) inside++
        if (pointInPolygon((k[0] + k[4]) / 2f, (k[1] + k[5]) / 2f, poly)) inside++
        return inside >= 5 * minFraction
    }

    /** ¿El punto está dentro del polígono? (polígono = [x0,y0,x1,y1,...], regla par-impar). */
    fun pointInPolygon(x: Float, y: Float, poly: FloatArray): Boolean {
        var inside = false
        val n = poly.size / 2
        var j = n - 1
        for (i in 0 until n) {
            val xi = poly[2 * i]; val yi = poly[2 * i + 1]
            val xj = poly[2 * j]; val yj = poly[2 * j + 1]
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside
            j = i
        }
        return inside
    }

    fun polygonBounds(poly: FloatArray): RectF {
        val r = RectF(poly[0], poly[1], poly[0], poly[1])
        for (i in 0 until poly.size / 2) r.union(poly[2 * i], poly[2 * i + 1])
        return r
    }

    /**
     * ¿El trazo "queda dentro" del lazo? Se pide que al menos [minFraction] de sus puntos
     * estén dentro, para tolerar lazos imprecisos sin borrar lo que apenas se rozó.
     */
    fun strokeInsideLasso(stroke: Stroke, poly: FloatArray, polyBounds: RectF, minFraction: Float = 0.6f): Boolean {
        if (!RectF.intersects(stroke.bounds, polyBounds)) return false
        var inside = 0
        for (p in stroke.points) if (pointInPolygon(p.x, p.y, poly)) inside++
        return inside >= stroke.points.size * minFraction
    }
}
