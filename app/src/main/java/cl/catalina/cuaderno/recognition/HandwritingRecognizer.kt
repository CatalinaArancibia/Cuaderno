package cl.catalina.cuaderno.recognition

import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.Ink
import com.google.mlkit.vision.digitalink.recognition.RecognitionContext
import com.google.mlkit.vision.digitalink.recognition.WritingArea
import cl.catalina.cuaderno.ink.model.Stroke
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Reconocimiento de escritura a mano con ML Kit Digital Ink Recognition, 100% en el dispositivo.
 *
 * El modelo de español (~20 MB) se descarga una sola vez (única vez que la app usa internet);
 * después funciona sin conexión.
 */
class HandwritingRecognizer {

    private val model = DigitalInkRecognitionModel.builder(DigitalInkRecognitionModelIdentifier.ES).build()
    private val manager = RemoteModelManager.getInstance()
    private var client: DigitalInkRecognizer? = null

    suspend fun isModelDownloaded(): Boolean = manager.isModelDownloaded(model).await()

    /** Descarga el modelo. Lanza una excepción si falla (p. ej., sin conexión). */
    suspend fun downloadModel() {
        manager.download(model, DownloadConditions.Builder().build()).await()
    }

    private fun client(): DigitalInkRecognizer = client ?: DigitalInkRecognition.getClient(
        DigitalInkRecognizerOptions.builder(model).setMaxResultCount(MAX_CANDIDATES).build(),
    ).also { client = it }

    /**
     * Reconoce una línea de escritura. Devuelve hasta [MAX_CANDIDATES] alternativas (la mejor primero).
     * [preContext] = lo escrito justo antes (ayuda a acertar con palabras que siguen una frase).
     */
    suspend fun recognize(strokes: List<Stroke>, preContext: String = ""): List<String> {
        if (strokes.isEmpty()) return emptyList()
        val ink = Ink.builder()
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        for (s in strokes) {
            val b = Ink.Stroke.builder()
            // Los puntos guardan el tiempo relativo al inicio del trazo; el id es el instante en que
            // terminó (en microsegundos). Con eso se reconstruye un tiempo absoluto aproximado.
            val start = s.id / 1000 - (s.points.lastOrNull()?.timeMs ?: 0L)
            for (p in s.points) {
                b.addPoint(Ink.Point.create(p.x, p.y, start + p.timeMs))
                minX = minOf(minX, p.x); maxX = maxOf(maxX, p.x)
                minY = minOf(minY, p.y); maxY = maxOf(maxY, p.y)
            }
            ink.addStroke(b.build())
        }
        val context = RecognitionContext.builder()
            .setPreContext(preContext.takeLast(20))
            .setWritingArea(WritingArea((maxX - minX).coerceAtLeast(1f), (maxY - minY).coerceAtLeast(1f)))
            .build()
        val result = client().recognize(ink.build(), context).await()
        return result.candidates.map { it.text }.filter { it.isNotBlank() }.distinct().take(MAX_CANDIDATES)
    }

    companion object {
        const val MAX_CANDIDATES = 3
    }
}

/** Espera una Task de Google Play Services desde una corrutina (sin librerías extra). */
suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
    addOnCanceledListener { cont.cancel() }
}
