package cl.catalina.cuaderno.ink

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/**
 * Fondo desenfocado de los elementos de vidrio del editor (repisa, paneles, píldoras).
 *
 * El lienzo es una View nativa que está DEBAJO de la capa de Compose, así que Compose no puede
 * desenfocarlo. En su lugar, el propio lienzo dibuja, dentro de cada zona de vidrio, una copia
 * reducida (1/8) y desenfocada de lo que muestra; Compose pinta encima el vidrio translúcido.
 *
 * Rendimiento (para no afectar la latencia del lápiz):
 *  - la copia se rehace solo cuando el lienzo lleva un rato quieto y el lápiz no está escribiendo
 *    ni cerca de la pantalla (hover); mientras se escribe, el fondo desenfocado queda congelado;
 *  - en el hilo principal solo se dibuja la copia pequeña (~2 ms); el desenfoque se hace en otro hilo;
 *  - cada cuadro solo dibuja un bitmap pequeño ampliado (casi gratis).
 * Funciona en todas las versiones de Android (no necesita RenderEffect).
 */
class GlassBackdrop(private val onReady: () -> Unit) {

    private class Region(val rect: RectF, val radius: Float)

    private val regions = ArrayList<Region>()
    private var blurred: Bitmap? = null
    private var viewW = 0
    private var viewH = 0
    /** Saturación del fondo (backdrop-filter: saturate(165%) del diseño). */
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
        colorFilter = android.graphics.ColorMatrixColorFilter(
            android.graphics.ColorMatrix().apply { setSaturation(cl.catalina.cuaderno.ui.theme.Sizes.SATURATION) },
        )
    }
    private val path = Path()
    private val main = Handler(Looper.getMainLooper())
    private var generation = 0

    val hasRegions: Boolean get() = regions.isNotEmpty()

    /** Copias de los rectángulos de vidrio (para no dibujar el trazo rápido encima de la repisa). */
    fun regionRects(): List<RectF> = regions.map { RectF(it.rect) }

    fun setRegions(list: List<Pair<RectF, Float>>) {
        regions.clear()
        list.mapTo(regions) { Region(RectF(it.first), it.second) }
    }

    /**
     * Rehace la copia desenfocada. [drawSnapshot] dibuja el contenido del lienzo (en coordenadas
     * de la vista) sobre el Canvas que recibe, ya reducido.
     */
    fun rebuild(width: Int, height: Int, drawSnapshot: (Canvas) -> Unit) {
        if (width <= 0 || height <= 0 || regions.isEmpty()) return
        val w = (width / SCALE).coerceAtLeast(1)
        val h = (height / SCALE).coerceAtLeast(1)
        val small = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(small)
        c.scale(w / width.toFloat(), h / height.toFloat())
        drawSnapshot(c)
        val gen = ++generation
        worker.execute {
            boxBlur(small, RADIUS)
            main.post {
                if (gen != generation) { small.recycle(); return@post }
                blurred?.recycle()
                blurred = small
                viewW = width
                viewH = height
                onReady()
            }
        }
    }

    /** Dibuja el fondo desenfocado dentro de cada zona de vidrio. */
    fun draw(canvas: Canvas) {
        val b = blurred ?: return
        if (b.isRecycled || regions.isEmpty()) return
        for (r in regions) {
            canvas.save()
            path.reset()
            path.addRoundRect(r.rect, r.radius, r.radius, Path.Direction.CW)
            canvas.clipPath(path)
            canvas.drawBitmap(b, null, RectF(0f, 0f, viewW.toFloat(), viewH.toFloat()), paint)
            canvas.restore()
        }
    }

    fun release() {
        generation++
        blurred?.recycle()
        blurred = null
    }

    internal companion object {
        /** La copia es 8 veces más chica: el desenfoque es barato y casi no usa memoria. */
        private const val SCALE = 8
        /** Radio del desenfoque en píxeles de la copia (≈ 40 px de pantalla tras 3 pasadas). */
        private const val RADIUS = 3
        private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "vidrio").apply { priority = Thread.MIN_PRIORITY } }

        /** Desenfoque de caja de 3 pasadas (se parece a uno gaussiano). */
        fun boxBlur(bmp: Bitmap, radius: Int) {
            val w = bmp.width
            val h = bmp.height
            val px = IntArray(w * h)
            bmp.getPixels(px, 0, w, 0, 0, w, h)
            val tmp = IntArray(w * h)
            repeat(3) {
                pass(px, tmp, w, h, radius, horizontal = true)
                pass(tmp, px, w, h, radius, horizontal = false)
            }
            bmp.setPixels(px, 0, w, 0, 0, w, h)
        }

        private fun pass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
            val lines = if (horizontal) h else w
            val len = if (horizontal) w else h
            val div = 2 * r + 1
            for (line in 0 until lines) {
                var a = 0; var rr = 0; var g = 0; var b = 0
                fun idx(i: Int): Int {
                    val k = i.coerceIn(0, len - 1)
                    return if (horizontal) line * w + k else k * w + line
                }
                for (i in -r..r) {
                    val p = src[idx(i)]
                    a += p ushr 24; rr += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF
                }
                for (i in 0 until len) {
                    dst[idx(i)] = ((a / div) shl 24) or ((rr / div) shl 16) or ((g / div) shl 8) or (b / div)
                    val pOut = src[idx(i - r)]
                    val pIn = src[idx(i + r + 1)]
                    a += (pIn ushr 24) - (pOut ushr 24)
                    rr += ((pIn shr 16) and 0xFF) - ((pOut shr 16) and 0xFF)
                    g += ((pIn shr 8) and 0xFF) - ((pOut shr 8) and 0xFF)
                    b += (pIn and 0xFF) - (pOut and 0xFF)
                }
            }
        }
    }
}
