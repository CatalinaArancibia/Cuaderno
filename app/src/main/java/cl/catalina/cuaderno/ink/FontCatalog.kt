package cl.catalina.cuaderno.ink

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.annotation.FontRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import androidx.core.content.res.ResourcesCompat
import cl.catalina.cuaderno.R
import cl.catalina.cuaderno.ink.model.TextElement
import cl.catalina.cuaderno.ink.model.TextMetrics

/** Grupos del selector de fuentes. */
enum class FontGroup(val label: String) {
    HANDWRITTEN("Manuscritas"),
    CALLIGRAPHIC("Caligráficas"),
    SIMPLE("Simples"),
    MINE("Mis fuentes"),
}

/**
 * Una fuente del selector: incluida en la app ([resId], archivo en res/font) o importada por
 * la usuaria ([file], en files/fonts).
 */
data class AppFont(
    val key: String,
    val displayName: String,
    @FontRes val resId: Int = 0,
    val group: FontGroup = FontGroup.HANDWRITTEN,
    val file: File? = null,
)

/**
 * Catálogo de fuentes para los bloques de texto.
 *
 * Incluidas: Google Fonts con licencia OFL o Apache 2.0 (licencias en assets/licencias). Para
 * agregar una, ver docs/FUENTES.md (copiar el .ttf a res/font y sumar una línea a [builtIn]).
 * Importadas: Ajustes → Fuentes → Importar fuente (se copian a files/fonts; clave "user:archivo").
 * La [AppFont.key] se guarda en la base de datos: no la cambies una vez usada.
 * Si una fuente ya no existe (p. ej. se eliminó una importada), el texto se muestra en Caveat.
 */
object FontCatalog {

    private val H = FontGroup.HANDWRITTEN
    private val C = FontGroup.CALLIGRAPHIC
    private val S = FontGroup.SIMPLE

    val builtIn = listOf(
        AppFont("caveat", "Caveat", R.font.caveat, H),
        AppFont("indie_flower", "Indie Flower", R.font.indie_flower, H),
        AppFont("kalam", "Kalam", R.font.kalam, H),
        AppFont("shadows_into_light", "Shadows Into Light", R.font.shadows_into_light, H),
        AppFont("gochi_hand", "Gochi Hand", R.font.gochi_hand, H),
        AppFont("handlee", "Handlee", R.font.handlee, H),
        AppFont("architects_daughter", "Architects Daughter", R.font.architects_daughter, H),
        AppFont("gloria_hallelujah", "Gloria Hallelujah", R.font.gloria_hallelujah, H),
        AppFont("reenie_beanie", "Reenie Beanie", R.font.reenie_beanie, H),
        AppFont("covered_by_your_grace", "Covered By Your Grace", R.font.covered_by_your_grace, H),
        AppFont("mynerve", "Mynerve", R.font.mynerve, H),
        AppFont("dancing_script", "Dancing Script", R.font.dancing_script, C),
        AppFont("pacifico", "Pacifico", R.font.pacifico, C),
        AppFont("satisfy", "Satisfy", R.font.satisfy, C),
        AppFont("sacramento", "Sacramento", R.font.sacramento, C),
        AppFont("great_vibes", "Great Vibes", R.font.great_vibes, C),
        AppFont("homemade_apple", "Homemade Apple", R.font.homemade_apple, C),
        AppFont("patrick_hand", "Patrick Hand", R.font.patrick_hand, S),
        AppFont("patrick_hand_sc", "Patrick Hand SC", R.font.patrick_handsc_regular, S),
        AppFont("delius", "Delius", R.font.delius, S),
        AppFont("coming_soon", "Coming Soon", R.font.comingsoon_regular, S),
        AppFont("pangolin", "Pangolin", R.font.pangolin_regular, S),
        AppFont("schoolbell", "Schoolbell", R.font.schoolbell, S),
        AppFont("amatic_sc", "Amatic SC", R.font.amatic_sc, S),
    )

    /** Fuentes importadas (se leen de files/fonts al iniciar). Observable desde Compose. */
    var userFonts by mutableStateOf<List<AppFont>>(emptyList())
        private set

    /** Claves de las fuentes favoritas (aparecen primero en el selector). */
    var favorites by mutableStateOf<Set<String>>(emptySet())
        private set

    /** Todas las fuentes: incluidas e importadas. */
    val fonts: List<AppFont> get() = builtIn + userFonts

    const val DEFAULT_KEY = "caveat"
    private const val USER_PREFIX = "user:"
    private val FONT_EXTENSIONS = setOf("ttf", "otf")

    private lateinit var appContext: Context
    private val typefaces = HashMap<String, Typeface>()
    private val measurePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val fontsDir: File get() = File(appContext.filesDir, "fonts").apply { mkdirs() }
    private val prefs get() = appContext.getSharedPreferences("fuentes", Context.MODE_PRIVATE)

    /** Se llama una vez desde CuadernoApplication. */
    fun init(context: Context) {
        appContext = context.applicationContext
        TextMetrics.measurer = { text, font, size -> synchronized(measurePaint) { measure(text, font, size, measurePaint) } }
        favorites = prefs.getStringSet("favoritas", emptySet())!!.toSet()
        reloadUserFonts()
    }

    private fun reloadUserFonts() {
        userFonts = (fontsDir.listFiles() ?: emptyArray())
            .filter { it.isFile && it.extension.lowercase() in FONT_EXTENSIONS }
            .sortedBy { it.name.lowercase() }
            .map { AppFont(USER_PREFIX + it.name, it.nameWithoutExtension, group = FontGroup.MINE, file = it) }
    }

    private var uiTypeface: Typeface? = null

    /** Inter (la fuente de la interfaz), para las fechas de las hojas de agenda. */
    fun uiTypeface(): Typeface = synchronized(typefaces) {
        uiTypeface ?: run {
            if (!::appContext.isInitialized) return@synchronized Typeface.DEFAULT
            (ResourcesCompat.getFont(appContext, R.font.inter) ?: Typeface.DEFAULT).also { uiTypeface = it }
        }
    }

    fun byKey(key: String): AppFont = fonts.firstOrNull { it.key == key } ?: builtIn.first { it.key == DEFAULT_KEY }

    fun toggleFavorite(key: String) {
        favorites = if (key in favorites) favorites - key else favorites + key
        prefs.edit().putStringSet("favoritas", favorites).apply()
    }

    /** Carga perezosa: cada fuente se lee la primera vez que se usa. */
    fun typeface(key: String): Typeface = synchronized(typefaces) {
        val font = byKey(key)
        typefaces.getOrPut(font.key) {
            if (!::appContext.isInitialized) return@synchronized Typeface.DEFAULT
            font.file?.let { loadFile(it) }
                ?: (if (font.resId != 0) ResourcesCompat.getFont(appContext, font.resId) else null)
                ?: Typeface.DEFAULT
        }
    }

    /** Lee un .ttf/.otf; null si Android no puede cargarlo. */
    private fun loadFile(file: File): Typeface? =
        try { Typeface.Builder(file).build() } catch (_: Exception) { null }

    /**
     * Copia la fuente elegida en el selector de documentos a files/fonts, comprueba que se pueda
     * cargar y la agrega a "Mis fuentes". Devuelve la fuente o un mensaje de error.
     * Llamar fuera del hilo principal.
     */
    fun import(uri: Uri): Result<AppFont> = runCatching {
        val resolver = appContext.contentResolver
        var name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: "fuente.ttf"
        val ext = name.substringAfterLast('.', "").lowercase()
        require(ext in FONT_EXTENSIONS) { "El archivo debe ser .ttf u .otf." }
        // Nombre de archivo seguro y sin repetir.
        val base = name.substringBeforeLast('.').replace(Regex("[^\\p{L}\\p{N} _-]"), "_").trim().ifEmpty { "fuente" }
        var target = File(fontsDir, "$base.$ext")
        var n = 2
        while (target.exists()) { target = File(fontsDir, "$base ($n).$ext"); n++ }
        val tmp = File(appContext.cacheDir, "fuente-importada.$ext")
        resolver.openInputStream(uri)?.use { input -> tmp.outputStream().use { input.copyTo(it) } }
            ?: error("No se pudo leer el archivo.")
        val tf = loadFile(tmp)
        if (tf == null) { tmp.delete(); error("Android no pudo cargar esta fuente (el archivo puede estar dañado).") }
        tmp.copyTo(target)
        tmp.delete()
        name = target.name
        reloadUserFonts()
        userFonts.first { it.key == USER_PREFIX + name }
    }

    /** Elimina una fuente importada. Los textos que la usaban se muestran en Caveat. */
    fun delete(font: AppFont) {
        val f = font.file ?: return
        f.delete()
        synchronized(typefaces) { typefaces.remove(font.key) }
        if (font.key in favorites) toggleFavorite(font.key)
        reloadUserFonts()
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
