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
    fun save(context: Context, fileName: String, mime: String, subfolder: String? = null, write: (OutputStream) -> Unit): String {
        val folder = if (subfolder == null) FOLDER else "$FOLDER/$subfolder"
        val safeName = fileName.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$folder")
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
            return "Descargas/$folder/$safeName"
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), folder).apply { mkdirs() }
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

    /**
     * Borra los archivos más viejos de Descargas/Cuaderno/[subfolder] y deja los [keep] más nuevos.
     * Solo ve los archivos que creó esta instalación de la app (los de antes de reinstalar quedan).
     */
    fun pruneOldest(context: Context, subfolder: String, keep: Int) {
        val folder = "$FOLDER/$subfolder"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val uris = ArrayList<android.net.Uri>()
            resolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Downloads._ID),
                "${MediaStore.Downloads.RELATIVE_PATH} = ?",
                arrayOf("${Environment.DIRECTORY_DOWNLOADS}/$folder/"),
                "${MediaStore.Downloads.DATE_ADDED} DESC",
            )?.use { c ->
                while (c.moveToNext()) {
                    uris += android.content.ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0))
                }
            }
            uris.drop(keep).forEach { runCatching { resolver.delete(it, null, null) } }
        } else {
            File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), folder).listFiles()
                ?.sortedByDescending { it.lastModified() }
                ?.drop(keep)
                ?.forEach { it.delete() }
        }
    }

    /** Nombre de archivo con fecha y hora, p. ej. "Cálculo 2026-12-03 18.40.png". */
    fun stamped(base: String, ext: String): String {
        val time = java.text.SimpleDateFormat("yyyy-MM-dd HH.mm", java.util.Locale.ROOT).format(java.util.Date())
        return "${base.trim().ifEmpty { "Cuaderno" }} $time.$ext"
    }
}
