package cl.catalina.cuaderno.ink

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.LruCache
import cl.catalina.cuaderno.ink.model.ImageElement
import java.io.File
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * Imágenes de la página ya decodificadas, en memoria.
 *
 * Leer una imagen del disco es lento: nunca se hace en el hilo principal. Si una imagen todavía
 * no está en memoria, [draw] dibuja un recuadro gris de reemplazo, pide la imagen en segundo
 * plano y, cuando llega, avisa a los [listeners] (el lienzo vuelve a dibujar sus cachés).
 */
object ImageCache {

    private const val TAG = "ImageCache"

    private lateinit var dir: File
    private val main = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "image-load") }
    private val loading: MutableSet<String> = Collections.synchronizedSet(HashSet())
    private val failed: MutableSet<String> = Collections.synchronizedSet(HashSet())

    /** Hasta ~64 MB de imágenes decodificadas. */
    private val cache = object : LruCache<String, Bitmap>(64 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    /** Se llaman en el hilo principal cuando termina de cargar una imagen. */
    val listeners = CopyOnWriteArrayList<() -> Unit>()

    private val placeholderFill = Paint().apply { color = 0x22000000 }
    private val placeholderStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x44000000
        style = Paint.Style.STROKE
        strokeWidth = 1f
    }
    private val tlRect = ThreadLocal.withInitial { RectF() }

    fun init(context: Context) {
        dir = File(context.filesDir, "images")
    }

    fun file(name: String) = File(dir, name)

    /** Dibuja la imagen en coordenadas de página (el lienzo ya tiene aplicada la matriz). */
    fun draw(canvas: Canvas, e: ImageElement, paint: Paint) {
        canvas.save()
        canvas.translate(e.x, e.y)
        if (e.rotation != 0f) canvas.rotate(e.rotation)
        val rect = tlRect.get()!!
        rect.set(0f, 0f, e.width, e.height)
        val bmp = cache.get(e.file)
        if (bmp != null) {
            paint.reset()
            paint.isFilterBitmap = true
            paint.isAntiAlias = true
            canvas.drawBitmap(bmp, null, rect, paint)
        } else {
            canvas.drawRect(rect, placeholderFill)
            canvas.drawRect(rect, placeholderStroke)
            request(e.file)
        }
        canvas.restore()
    }

    private fun request(name: String) {
        if (name in failed || !loading.add(name)) return
        executor.execute {
            val bmp = try {
                BitmapFactory.decodeFile(file(name).path)
            } catch (e: OutOfMemoryError) {
                Log.w(TAG, "Sin memoria para $name", e)
                null
            }
            main.post {
                loading.remove(name)
                if (bmp == null) {
                    failed += name // archivo perdido o dañado: queda el recuadro gris
                } else {
                    cache.put(name, bmp)
                    listeners.forEach { it() }
                }
            }
        }
    }

    /**
     * Para dibujar fuera de la pantalla (miniaturas, exportar), en un hilo de fondo: lee la imagen
     * del disco si aún no está en memoria. No usar en el hilo principal.
     */
    fun loadSync(name: String): Bitmap? {
        cache.get(name)?.let { return it }
        if (name in failed) return null
        val bmp = try {
            BitmapFactory.decodeFile(file(name).path)
        } catch (e: OutOfMemoryError) {
            null
        } ?: return null
        cache.put(name, bmp)
        return bmp
    }

    /** Deja en memoria una imagen recién importada (así se ve sin esperar). */
    fun put(name: String, bmp: Bitmap) {
        failed -= name
        cache.put(name, bmp)
    }
}
