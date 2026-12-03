package cl.catalina.cuaderno.export

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.OutputStream

/**
 * Guarda archivos en Descargas/Cuaderno para que los veas en "Archivos" y los compartas.
 *
 * Desde Android 10 se usa MediaStore: la app puede crear archivos en Descargas sin pedir ningún
 * permiso. En Android 8–9 eso exigiría el permiso de almacenamiento, así que ahí se guardan en la
 * carpeta de la app (Android/data/cl.catalina.cuaderno/files/Download/Cuaderno).
 */
object DownloadsSaver {

    const val FOLDER = "Cuaderno"

    /**
     * Crea [fileName] y deja que [write] escriba su contenido. Devuelve dónde quedó, para mostrarlo.
     * Si [write] falla, el archivo a medio escribir se borra.
     */
    fun save(context: Context, fileName: String, mime: String, write: (OutputStream) -> Unit): String {
        val safeName = fileName.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER")
                // "Pendiente" mientras se escribe: otras apps no ven un archivo incompleto.
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("No se pudo crear el archivo en Descargas")
            try {
                resolver.openOutputStream(uri)?.use(write) ?: error("No se pudo escribir el archivo")
                resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
            return "Descargas/$FOLDER/$safeName"
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), FOLDER).apply { mkdirs() }
            val file = File(dir, safeName)
            try {
                file.outputStream().use(write)
            } catch (e: Exception) {
                file.delete()
                throw e
            }
            return file.path
        }
    }

    /** Nombre de archivo con fecha y hora, p. ej. "Cálculo 2026-12-03 18.40.png". */
    fun stamped(base: String, ext: String): String {
        val time = java.text.SimpleDateFormat("yyyy-MM-dd HH.mm", java.util.Locale.ROOT).format(java.util.Date())
        return "${base.trim().ifEmpty { "Cuaderno" }} $time.$ext"
    }
}
