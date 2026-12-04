package cl.catalina.cuaderno.ink

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import cl.catalina.cuaderno.ink.model.InkTool
import cl.catalina.cuaderno.ink.model.Stroke
import cl.catalina.cuaderno.ink.model.StrokePoint
import cl.catalina.cuaderno.ink.model.StrokeStyle
import java.nio.ByteBuffer
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Dibuja trazos sobre un Canvas que ya tiene aplicada la transformación página → pantalla.
 * La misma función se usa para el trazo en curso, la caché y las vistas previas,
 * así se ven idénticos en todos lados. Los Path de trabajo son uno por hilo (ThreadLocal): así
 * también se puede dibujar en segundo plano (miniaturas, exportar) sin chocar con la pantalla.
 */
object StrokeRenderer {

    private val tlPath = ThreadLocal.withInitial { Path() }
    private val tlPath2 = ThreadLocal.withInitial { Path() }
    private val path: Path get() = tlPath.get()!!
    private val path2: Path get() = tlPath2.get()!!
    private val srcMode = PorterDuffXfermode(PorterDuff.Mode.SRC)

    /**
     * Textura granulada del lápiz: un mosaico de ruido en escala de alfa (ALPHA_8).
     * Con un shader ALPHA_8 la pintura conserva su color y el mosaico solo modula la opacidad.
     * La textura está fija a la página (no al trazo), como el grano de un papel real.
     */
    private val grainShader: BitmapShader by lazy {
        val size = 128
        val rnd = Random(7)
        val bytes = ByteArray(size * size) {
            val v = if (rnd.nextFloat() < 0.14f) 0.12f else 0.5f + 0.5f * rnd.nextFloat()
            (v * 255).toInt().toByte()
        }
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ALPHA_8)
        bmp.copyPixelsFromBuffer(ByteBuffer.wrap(bytes))
        BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
            setLocalMatrix(Matrix().apply { setScale(0.6f, 0.6f) }) // 1 grano ≈ 0,6 pt
        }
    }

    fun draw(canvas: Canvas, stroke: Stroke, paint: Paint) =
        drawPoints(canvas, stroke.points, stroke.style, paint)

    fun drawPoints(canvas: Canvas, points: List<StrokePoint>, style: StrokeStyle, paint: Paint) {
        if (points.isEmpty()) return
        paint.reset()
        paint.isAntiAlias = true
        paint.color = style.color
        // Opacidad del bolígrafo y la pluma: el trazo se dibuja opaco en una capa propia y la
        // capa se aplica con la opacidad. Así los tramos que se solapan no se oscurecen.
        val alpha = android.graphics.Color.alpha(style.color)
        if (alpha < 255 && (style.tool == InkTool.BALLPOINT || style.tool == InkTool.FOUNTAIN)) {
            var l = points[0].x; var t = points[0].y; var r = l; var b = t
            for (p in points) {
                if (p.x < l) l = p.x
                if (p.x > r) r = p.x
                if (p.y < t) t = p.y
                if (p.y > b) b = p.y
            }
            val pad = style.width * 1.5f + 1f
            val save = canvas.saveLayerAlpha(l - pad, t - pad, r + pad, b + pad, alpha)
            val opaque = style.copy(color = style.color or 0xFF000000.toInt())
            paint.color = opaque.color
            if (style.tool == InkTool.BALLPOINT) drawBallpoint(canvas, points, opaque, paint)
            else drawFountain(canvas, points, opaque, paint)
            canvas.restoreToCount(save)
            return
        }
        when (style.tool) {
            InkTool.BALLPOINT -> drawBallpoint(canvas, points, style, paint)
            InkTool.FOUNTAIN -> drawFountain(canvas, points, style, paint)
            InkTool.PENCIL -> drawPencil(canvas, points, style, paint)
            InkTool.HIGHLIGHTER -> drawHighlighter(canvas, points, style, paint)
        }
    }

    // ---------------------------------------------------------------- bolígrafo

    /** Grosor casi constante: entre 80 % y 120 % del base según la presión. */
    private fun ballpointWidth(base: Float, pressure: Float) = base * (0.8f + 0.4f * pressure)

    private fun drawBallpoint(canvas: Canvas, points: List<StrokePoint>, style: StrokeStyle, paint: Paint) {
        if (points.size == 1) {
            val p = points[0]
            paint.style = Paint.Style.FILL
            canvas.drawCircle(p.x, p.y, ballpointWidth(style.width, p.pressure) / 2f, paint)
            return
        }
        // Cada segmento es una línea con extremos redondos; al solaparse forman un trazo
        // continuo cuyo grosor sigue la presión punto a punto.
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        var prev = points[0]
        var prevW = ballpointWidth(style.width, prev.pressure)
        for (i in 1 until points.size) {
            val p = points[i]
            val w = ballpointWidth(style.width, p.pressure)
            paint.strokeWidth = (prevW + w) / 2f
            canvas.drawLine(prev.x, prev.y, p.x, p.y, paint)
            prev = p
            prevW = w
        }
    }

    // ---------------------------------------------------------------- pluma

    /**
     * Simula una punta biselada: la punta es un segmento de largo fijo con ángulo fijo que se
     * arrastra por el recorrido. Cada tramo entre dos puntos es el cuadrilátero que barre.
     * Así el grosor depende de la dirección (fino si se mueve paralelo a la punta,
     * ancho si se mueve perpendicular) y la presión cambia el largo de la punta.
     */
    private fun drawFountain(canvas: Canvas, points: List<StrokePoint>, style: StrokeStyle, paint: Paint) {
        val rad = Math.toRadians(style.nibAngleDeg.toDouble())
        val nx = cos(rad).toFloat()
        val ny = -sin(rad).toFloat() // en pantalla la Y crece hacia abajo
        fun half(p: StrokePoint) = style.width * (0.55f + 0.65f * p.pressure) / 2f
        val hairline = style.width * 0.12f

        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeWidth = hairline

        if (points.size == 1) {
            val p = points[0]
            val h = half(p)
            canvas.drawLine(p.x - nx * h, p.y - ny * h, p.x + nx * h, p.y + ny * h, paint)
            return
        }

        // Todos los cuadriláteros van en un solo Path con la misma orientación: así se unen
        // sin costuras de antialiasing entre tramos.
        path.reset()
        path.fillType = Path.FillType.WINDING
        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            val ha = half(a)
            val hb = half(b)
            val x1 = a.x + nx * ha; val y1 = a.y + ny * ha
            val x2 = b.x + nx * hb; val y2 = b.y + ny * hb
            val x3 = b.x - nx * hb; val y3 = b.y - ny * hb
            val x4 = a.x - nx * ha; val y4 = a.y - ny * ha
            val area = (x1 * y2 - x2 * y1) + (x2 * y3 - x3 * y2) + (x3 * y4 - x4 * y3) + (x4 * y1 - x1 * y4)
            if (area >= 0f) {
                path.moveTo(x1, y1); path.lineTo(x2, y2); path.lineTo(x3, y3); path.lineTo(x4, y4)
            } else {
                path.moveTo(x4, y4); path.lineTo(x3, y3); path.lineTo(x2, y2); path.lineTo(x1, y1)
            }
            path.close()
        }
        // Línea fina de base para que los tramos paralelos a la punta no desaparezcan.
        path2.reset()
        path2.moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) path2.lineTo(points[i].x, points[i].y)
        canvas.drawPath(path2, paint)

        paint.style = Paint.Style.FILL
        canvas.drawPath(path, paint)
    }

    // ---------------------------------------------------------------- lápiz

    /**
     * Grosor y opacidad crecen con la presión; el grano viene del shader.
     * Se dibuja en una capa propia con modo SRC para que los tramos solapados no se
     * oscurezcan en cada unión (cada tramo reemplaza al anterior en vez de sumarse).
     */
    private fun drawPencil(canvas: Canvas, points: List<StrokePoint>, style: StrokeStyle, paint: Paint) {
        var l = points[0].x; var t = points[0].y; var r = l; var b = t
        for (p in points) {
            if (p.x < l) l = p.x
            if (p.x > r) r = p.x
            if (p.y < t) t = p.y
            if (p.y > b) b = p.y
        }
        val pad = style.width * 1.5f
        val save = canvas.saveLayer(l - pad, t - pad, r + pad, b + pad, null)

        paint.shader = grainShader
        paint.xfermode = srcMode
        paint.strokeCap = Paint.Cap.ROUND
        val baseAlpha = android.graphics.Color.alpha(style.color) / 255f
        fun width(p: StrokePoint) = style.width * (0.5f + 0.8f * p.pressure)
        fun alpha(p: StrokePoint) = ((0.35f + 0.65f * p.pressure) * baseAlpha * 255).toInt()

        if (points.size == 1) {
            val p = points[0]
            paint.style = Paint.Style.FILL
            paint.alpha = alpha(p)
            canvas.drawCircle(p.x, p.y, width(p) / 2f, paint)
        } else {
            paint.style = Paint.Style.STROKE
            for (i in 1 until points.size) {
                val a = points[i - 1]
                val p = points[i]
                paint.strokeWidth = (width(a) + width(p)) / 2f
                paint.alpha = (alpha(a) + alpha(p)) / 2
                canvas.drawLine(a.x, a.y, p.x, p.y, paint)
            }
        }
        canvas.restoreToCount(save)
    }

    // ---------------------------------------------------------------- destacador

    /**
     * Punta plana de grosor constante, semitransparente. Todo el trazo es un único Path
     * (suavizado con curvas cuadráticas), así la transparencia es pareja aunque el trazo se cruce.
     * La vista lo dibuja en una capa DEBAJO de la tinta.
     */
    private fun drawHighlighter(canvas: Canvas, points: List<StrokePoint>, style: StrokeStyle, paint: Paint) {
        paint.alpha = (ToolDefaults.HIGHLIGHTER_ALPHA * 255).toInt()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = style.width
        paint.strokeCap = Paint.Cap.SQUARE
        paint.strokeJoin = Paint.Join.ROUND
        path.reset()
        val first = points[0]
        path.moveTo(first.x, first.y)
        if (points.size == 1) {
            path.lineTo(first.x + 0.01f, first.y)
        } else {
            for (i in 1 until points.size - 1) {
                val p = points[i]
                val n = points[i + 1]
                path.quadTo(p.x, p.y, (p.x + n.x) / 2f, (p.y + n.y) / 2f)
            }
            val last = points.last()
            path.lineTo(last.x, last.y)
        }
        canvas.drawPath(path, paint)
    }
}
