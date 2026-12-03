package cl.catalina.cuaderno.recognition

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF
import android.util.LruCache
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File

/** Una línea de texto encontrada en una imagen, con su rectángulo en píxeles de la imagen. */
class OcrLine(val text: String, val box: RectF)

/**
 * Extrae texto de imágenes y de PDFs escaneados (Fase 18) con ML Kit Text Recognition.
 * Usa el modelo latino INCLUIDO en la app (sirve para español): funciona sin internet y sin
 * descargar nada. Los resultados de los archivos de imagen se guardan en una caché pequeña
 * (los archivos nunca cambian: cada imagen insertada tiene un nombre único).
 */
object TextExtractor {

    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val cache = LruCache<String, List<OcrLine>>(64)

    suspend fun recognize(bitmap: Bitmap): List<OcrLine> {
        val result = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
        return result.textBlocks.flatMap { block ->
            block.lines.mapNotNull { line ->
                val b = line.boundingBox ?: return@mapNotNull null
                line.text.takeIf { it.isNotBlank() }?.let { OcrLine(it, RectF(b)) }
            }
        }
    }

    /** OCR de un archivo de imagen; devuelve también su tamaño en píxeles (para ubicar las líneas). */
    suspend fun recognizeFile(file: File): Pair<List<OcrLine>, Pair<Int, Int>>? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, opts)
        if (opts.outWidth <= 0) return null
        val size = opts.outWidth to opts.outHeight
        cache.get(file.path)?.let { return it to size }
        val bmp = BitmapFactory.decodeFile(file.path) ?: return null
        return try {
            val lines = recognize(bmp)
            cache.put(file.path, lines)
            lines to size
        } finally {
            bmp.recycle()
        }
    }

    /** Une las líneas en un texto (de arriba hacia abajo). */
    fun joinLines(lines: List<OcrLine>): String = lines.joinToString("\n") { it.text }
}
