package cl.catalina.cuaderno.audio

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import java.io.File
import java.util.UUID

/**
 * Graba y reproduce el audio de un cuaderno (Fase 19). Los archivos (AAC en .m4a) quedan en
 * files/audio/. La sincronización con la escritura no necesita nada especial: cada trazo guarda
 * cuándo se hizo (su id es la hora en microsegundos) y cada grabación, cuándo empezó.
 */
class AudioController(private val context: Context) {

    private val dir get() = File(context.filesDir, "audio").apply { mkdirs() }
    fun file(name: String) = File(dir, name)

    // ------------------------------------------------------------------ grabar

    private var recorder: MediaRecorder? = null
    private var recName: String? = null
    var recordStartedAt = 0L
        private set
    val isRecording get() = recorder != null

    /** Empieza a grabar. Devuelve false si el micrófono no está disponible. */
    fun startRecording(): Boolean {
        if (recorder != null) return true
        val name = "rec_${UUID.randomUUID()}.m4a"
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        return try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(96_000)
            r.setAudioSamplingRate(44_100)
            r.setOutputFile(file(name).path)
            r.prepare()
            r.start()
            recorder = r
            recName = name
            recordStartedAt = System.currentTimeMillis()
            true
        } catch (e: Exception) {
            Log.e(TAG, "No se pudo empezar a grabar", e)
            r.release()
            file(name).delete()
            false
        }
    }

    /** Termina la grabación. Devuelve (archivo, hora de inicio, duración en ms), o null si falló. */
    fun stopRecording(): Triple<String, Long, Long>? {
        val r = recorder ?: return null
        val name = recName
        recorder = null
        recName = null
        val duration = System.currentTimeMillis() - recordStartedAt
        val ok = runCatching { r.stop() }.isSuccess // falla si se grabó menos de ~1 s
        r.release()
        if (!ok || name == null) { name?.let { file(it).delete() }; return null }
        return Triple(name, recordStartedAt, duration)
    }

    // ------------------------------------------------------------------ reproducir

    private var player: MediaPlayer? = null
    var playingFile: String? = null
        private set
    val isPlaying get() = runCatching { player?.isPlaying == true }.getOrDefault(false)
    val position get() = runCatching { player?.currentPosition ?: 0 }.getOrDefault(0)
    val duration get() = runCatching { player?.duration ?: 0 }.getOrDefault(0)

    /** Reproduce [name] desde [fromMs]. */
    fun play(name: String, fromMs: Int = 0, onComplete: () -> Unit = {}): Boolean {
        if (playingFile != name) {
            stopPlayback()
            val p = MediaPlayer()
            try {
                p.setDataSource(file(name).path)
                p.prepare()
            } catch (e: Exception) {
                Log.e(TAG, "No se pudo abrir $name", e)
                p.release()
                return false
            }
            p.setOnCompletionListener { onComplete() }
            player = p
            playingFile = name
        }
        player?.seekTo(fromMs.coerceAtLeast(0))
        player?.start()
        return true
    }

    fun pause() { runCatching { player?.pause() } }
    fun resume() { runCatching { player?.start() } }
    fun seekTo(ms: Int) { runCatching { player?.seekTo(ms.coerceAtLeast(0)) } }

    fun stopPlayback() {
        player?.release()
        player = null
        playingFile = null
    }

    fun release() {
        stopRecording()
        stopPlayback()
    }

    private companion object {
        const val TAG = "AudioController"
    }
}
