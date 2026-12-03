package cl.catalina.cuaderno.ink

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.annotation.FontRes
import androidx.core.content.res.ResourcesCompat
import cl.catalina.cuaderno.R
import cl.catalina.cuaderno.ink.model.TextElement
import cl.catalina.cuaderno.ink.model.TextMetrics

/** Una fuente incluida en la app (archivo en res/font). */
data class AppFont(val key: String, val displayName: String, @FontRes val resId: Int)

/**
 * Catálogo de fuentes para los bloques de texto. Todas son de Google Fonts con licencia OFL
 * (las licencias van en assets/licencias).
 *
 * Para agregar una fuente: ver docs/FUENTES.md (copiar el .ttf a res/font y sumar una línea aquí).
 * La [AppFont.key] se guarda en la base de datos: no la cambies una vez usada.
 */
object FontCatalog {

    val fonts = listOf(
        AppFont("caveat", "Caveat", R.font.caveat),
        AppFont("patrick_hand", "Patrick Hand", R.font.patrick_hand),
        AppFont("dancing_script", "Dancing Script", R.font.dancing_script),
        AppFont("indie_flower", "Indie Flower", R.font.indie_flower),
        AppFont("kalam", "Kalam", R.font.kalam),
        AppFont("shadows_into_light", "Shadows Into Light", R.font.shadows_into_light),
        AppFont("gochi_hand", "Gochi Hand", R.font.gochi_hand),
        AppFont("pacifico", "Pacifico", R.font.pacifico),
    )

    const val DEFAULT_KEY = "caveat"

    private lateinit var appContext: Context
    private val typefaces = HashMap<String, Typeface>()
    private val measurePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** Se llama una vez desde CuadernoApplication. */
    fun init(context: Context) {
        appContext = context.applicationContext
        TextMetrics.measurer = { text, font, size -> synchronized(measurePaint) { measure(text, font, size, measurePaint) } }
    }

    fun byKey(key: String): AppFont = fonts.firstOrNull { it.key == key } ?: fonts.first { it.key == DEFAULT_KEY }

    /** Carga perezosa: cada fuente se lee del APK la primera vez que se usa. */
    fun typeface(key: String): Typeface = synchronized(typefaces) {
        val font = byKey(key)
        typefaces.getOrPut(font.key) {
            if (!::appContext.isInitialized) return@synchronized Typeface.DEFAULT
            ResourcesCompat.getFont(appContext, font.resId) ?: Typeface.DEFAULT
        }
    }

    private fun setup(paint: Paint, font: String, size: Float) {
        paint.typeface = typeface(font)
        paint.textSize = size
    }

    /** Ancho y alto del bloque (varias líneas separadas por \n). */
    fun measure(text: String, font: String, size: Float, paint: Paint): FloatArray {
        setup(paint, font, size)
        val lines = text.split('\n')
        var w = 0f
        for (l in lines) w = maxOf(w, paint.measureText(l))
        return floatArrayOf(w.coerceAtLeast(size * 0.3f), lines.size * paint.fontSpacing)
    }

    /** Dibuja el bloque de texto (en coordenadas de página). */
    fun draw(canvas: Canvas, t: TextElement, paint: Paint) {
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.color = t.color
        setup(paint, t.font, t.size)
        canvas.save()
        canvas.translate(t.x, t.y)
        if (t.rotation != 0f) canvas.rotate(t.rotation)
        val spacing = paint.fontSpacing
        var baseline = -paint.fontMetrics.ascent
        for (line in t.text.split('\n')) {
            canvas.drawText(line, 0f, baseline, paint)
            baseline += spacing
        }
        canvas.restore()
    }
}
