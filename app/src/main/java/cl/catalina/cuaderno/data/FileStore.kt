package cl.catalina.cuaderno.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Archivos de la app en el almacenamiento interno (files/), que nadie más puede leer y que no
 * necesitan permisos: portadas (files/covers/) y PDFs importados (files/pdfs/).
 */
class FileStore(private val context: Context) {

    private val coversDir: File get() = File(context.filesDir, "covers").apply { mkdirs() }

    fun coverFile(name: String): File = File(coversDir, name)

    /**
     * Copia la imagen elegida en el Photo Picker a files/covers/, reducida a 1200 px como máximo
     * (una portada no necesita más) y en JPEG. Devuelve el nombre del archivo nuevo.
     */
    suspend fun importCoverImage(uri: Uri): String = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        // 1) Solo leer el tamaño, para decodificar ya reducida y no gastar memoria.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_COVER_PX) sample *= 2
        // 2) Decodificar y ajustar a MAX_COVER_PX.
        val decoded = resolver.openInputStream(uri).use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("No se pudo leer la imagen")
        val scale = MAX_COVER_PX.toFloat() / max(decoded.width, decoded.height)
        val bmp = if (scale < 1f) {
            Bitmap.createScaledBitmap(decoded, (decoded.width * scale).roundToInt(), (decoded.height * scale).roundToInt(), true)
                .also { if (it !== decoded) decoded.recycle() }
        } else decoded
        val name = "$USER_COVER_PREFIX${UUID.randomUUID()}.jpg"
        coverFile(name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bmp.recycle()
        name
    }

    /**
     * Imágenes propias de portada guardadas ("Mis imágenes"), la más reciente primero.
     * Las que se importan con el Photo Picker se llaman cover_*.jpg y NO se borran al cambiar
     * la portada ni al eliminar el cuaderno: quedan para volver a usarlas.
     */
    fun savedCovers(): List<String> =
        coversDir.listFiles { f -> f.name.startsWith(USER_COVER_PREFIX) }
            ?.sortedByDescending { it.lastModified() }?.map { it.name }.orEmpty()

    /**
     * Portadas que vienen con la app: cada imagen de assets/portadas/ (jpg, png o webp) se copia
     * UNA vez a "Mis imágenes" (cover_default_<nombre>.jpg), reducida como las importadas.
     * Se recuerda cuáles ya se copiaron (prefs "interfaz" → "portadasIncluidas"), así que si
     * quitas una de la galería no vuelve a aparecer, y las nuevas que se agreguen a la carpeta
     * aparecen en la siguiente versión de la app.
     */
    fun seedDefaultCovers() {
        val prefs = context.getSharedPreferences("interfaz", Context.MODE_PRIVATE)
        val done = prefs.getStringSet("portadasIncluidas", emptySet()).orEmpty().toMutableSet()
        val assets = context.assets.list(DEFAULT_COVERS_ASSETS).orEmpty()
            .filter { n -> n.substringAfterLast('.').lowercase() in setOf("jpg", "jpeg", "png", "webp") }
            .filter { it !in done }
        if (assets.isEmpty()) return
        for (asset in assets) {
            runCatching {
                val decoded = context.assets.open("$DEFAULT_COVERS_ASSETS/$asset").use { BitmapFactory.decodeStream(it) }
                    ?: error("imagen ilegible")
                val scale = MAX_COVER_PX.toFloat() / max(decoded.width, decoded.height)
                val bmp = if (scale < 1f) {
                    Bitmap.createScaledBitmap(decoded, (decoded.width * scale).roundToInt(), (decoded.height * scale).roundToInt(), true)
                        .also { if (it !== decoded) decoded.recycle() }
                } else decoded
                val base = asset.substringBeforeLast('.').lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
                coverFile("${USER_COVER_PREFIX}default_$base.jpg").outputStream().use {
                    bmp.compress(Bitmap.CompressFormat.JPEG, 92, it)
                }
                bmp.recycle()
                done += asset
            }
        }
        prefs.edit().putStringSet("portadasIncluidas", done).apply()
    }

    fun deleteCover(name: String?) {
        if (name != null) coverFile(name).delete()
    }

    /** Las portadas automáticas (primera página de un PDF) no son de la galería y sí se borran. */
    fun isAutoCover(name: String) = name.startsWith(PDF_COVER_PREFIX)

    /** Guarda un bitmap como portada (p. ej., la primera página de un PDF). Devuelve el nombre. */
    fun saveCoverBitmap(bmp: Bitmap): String {
        val name = "$PDF_COVER_PREFIX${UUID.randomUUID()}.jpg"
        coverFile(name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return name
    }

    // ------------------------------------------------------------------ imágenes (Fase 10)

    private val imagesDir: File by lazy { File(context.filesDir, "images") }

    /**
     * Copia una imagen (Photo Picker o portapapeles) a files/images/, reducida a 2048 px como
     * máximo. Si tiene transparencia se guarda en PNG (para no perderla); si no, en JPEG.
     * Devuelve el archivo nuevo y el bitmap ya decodificado (para mostrarlo sin releerlo).
     */
    suspend fun importImage(uri: Uri): ImportedImage = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) error("No es una imagen")
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_IMAGE_PX) sample *= 2
        val decoded = resolver.openInputStream(uri).use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("No se pudo leer la imagen")
        val scale = MAX_IMAGE_PX.toFloat() / max(decoded.width, decoded.height)
        val bmp = if (scale < 1f) {
            Bitmap.createScaledBitmap(decoded, (decoded.width * scale).roundToInt(), (decoded.height * scale).roundToInt(), true)
                .also { if (it !== decoded) decoded.recycle() }
        } else decoded
        imagesDir.mkdirs()
        val png = bmp.hasAlpha()
        val name = "img_${UUID.randomUUID()}.${if (png) "png" else "jpg"}"
        File(imagesDir, name).outputStream().use {
            bmp.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 92, it)
        }
        ImportedImage(name, bmp)
    }

    fun imageFile(name: String): File = File(imagesDir, name)

    /**
     * Borra las imágenes que ya ningún elemento usa (borradas de la página hace tiempo).
     * Solo las de más de una hora: una recién insertada quizás aún no se guardó en Room.
     */
    fun deleteUnusedImages(used: Set<String>) {
        val limit = System.currentTimeMillis() - 60 * 60 * 1000L
        imagesDir.listFiles()?.forEach { f ->
            if (f.name !in used && f.lastModified() < limit) f.delete()
        }
    }

    // ------------------------------------------------------------------ PDFs (Fase 9)

    // Sin mkdirs() aquí: pdfFile() se usa desde el hilo principal y no debe tocar el disco.
    private val pdfsDir: File by lazy { File(context.filesDir, "pdfs") }

    fun pdfFile(name: String): File = File(pdfsDir, name)

    /**
     * Copia el PDF elegido en el selector de documentos a files/pdfs/ (el permiso de lectura que da
     * el selector es temporal; la copia queda para siempre). Devuelve el nombre del archivo nuevo.
     */
    suspend fun importPdf(uri: Uri): String = withContext(Dispatchers.IO) {
        val name = "pdf_${UUID.randomUUID()}.pdf"
        pdfsDir.mkdirs()
        val target = pdfFile(name)
        try {
            val input = context.contentResolver.openInputStream(uri) ?: error("No se pudo abrir el archivo")
            input.use { inp -> target.outputStream().use { inp.copyTo(it) } }
        } catch (e: Exception) {
            target.delete()
            throw e
        }
        name
    }

    fun deletePdf(name: String?) {
        if (name != null) pdfFile(name).delete()
    }

    /** Nombre visible del archivo elegido (sin ".pdf"), o null si el sistema no lo informa. */
    fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()?.removeSuffix(".pdf")?.removeSuffix(".PDF")?.takeIf { it.isNotBlank() }

    private companion object {
        const val USER_COVER_PREFIX = "cover_"
        const val PDF_COVER_PREFIX = "pdfcover_"
        /** Carpeta de assets con las portadas que vienen con la app (app/src/main/assets/portadas). */
        const val DEFAULT_COVERS_ASSETS = "portadas"
        const val MAX_COVER_PX = 1200
        const val MAX_IMAGE_PX = 2048
    }
}

/** Imagen recién copiada: nombre del archivo en files/images/ y su bitmap. */
class ImportedImage(val name: String, val bitmap: Bitmap)
