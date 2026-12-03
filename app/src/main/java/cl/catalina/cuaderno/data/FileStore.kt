package cl.catalina.cuaderno.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Archivos de la app en el almacenamiento interno (files/), que nadie más puede leer y que no
 * necesitan permisos. Por ahora solo portadas; luego imágenes y PDFs.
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
        val name = "cover_${UUID.randomUUID()}.jpg"
        coverFile(name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bmp.recycle()
        name
    }

    /** Copia una portada (al duplicar un cuaderno). Devuelve el nombre nuevo. */
    fun copyCover(name: String): String? {
        val src = coverFile(name)
        if (!src.exists()) return null
        val newName = "cover_${UUID.randomUUID()}.jpg"
        src.copyTo(coverFile(newName))
        return newName
    }

    fun deleteCover(name: String?) {
        if (name != null) coverFile(name).delete()
    }

    private companion object {
        const val MAX_COVER_PX = 1200
    }
}
