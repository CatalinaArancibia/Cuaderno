package cl.catalina.cuaderno.export

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.util.Log
import cl.catalina.cuaderno.data.NotebookRepository
import cl.catalina.cuaderno.data.db.CuadernoDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Copia de seguridad completa en un .zip (base de datos + portadas + imágenes + PDFs + stickers +
 * plantillas + audios) y su restauración.
 *
 * Restaurar reemplaza TODO lo que hay en la app. Como la base de datos está abierta mientras la
 * app corre, la restauración se hace en dos pasos:
 *  1. se descomprime el .zip en una carpeta temporal y se revisa que sea válido;
 *  2. se reinicia la app y, antes de abrir la base de datos ([applyPendingRestore], llamado desde
 *     CuadernoApplication), se cambian los archivos.
 */
object BackupManager {

    private const val TAG = "BackupManager"
    private const val DB_ENTRY = "cuaderno.db"
    private const val INFO_ENTRY = "cuaderno-respaldo.txt"
    private const val RESTORE_DIR = "restauracion"
    private const val RESTORE_READY = "restauracion.lista"

    /** Carpetas de files/ que forman parte del respaldo. */
    val DATA_DIRS = listOf("covers", "images", "pdfs", "stickers", "templates", "audio", "fonts")

    /** Crea el respaldo en Descargas/Cuaderno. Devuelve dónde quedó. */
    suspend fun create(context: Context, repo: NotebookRepository): String = withContext(Dispatchers.IO) {
        repo.checkpointDatabase()
        DownloadsSaver.save(context, DownloadsSaver.stamped("Respaldo Cuaderno", "zip"), "application/zip") { out ->
            writeZip(context, out)
        }
    }

    private fun writeZip(context: Context, out: java.io.OutputStream) {
        val dbFile = context.getDatabasePath(CuadernoDatabase.FILE_NAME)
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(INFO_ENTRY))
            zip.write("Respaldo de Cuaderno\nversion_bd=${CuadernoDatabase.VERSION}\nfecha=${System.currentTimeMillis()}\n".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(DB_ENTRY))
            dbFile.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
            for (dir in DATA_DIRS) {
                File(context.filesDir, dir).listFiles()?.forEach { f ->
                    if (!f.isFile) return@forEach
                    zip.putNextEntry(ZipEntry("$dir/${f.name}"))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
    }

    // ------------------------------------------------------------------ respaldo automático
    // Copia completa en Descargas/Cuaderno/Respaldos automáticos al salir de la app (o al ir a
    // otra), si hubo cambios y pasaron al menos 10 minutos desde la anterior. Se guardan las
    // últimas AUTO_KEEP. Esos archivos quedan en el dispositivo aunque se desinstale la app, y se
    // recuperan con "Restaurar copia de seguridad".

    const val AUTO_SUBFOLDER = "Respaldos automáticos"
    private const val AUTO_KEEP = 3
    private const val AUTO_MIN_INTERVAL_MS = 10 * 60 * 1000L
    private const val AUTO_PREFS = "respaldo"
    private val autoMutex = kotlinx.coroutines.sync.Mutex()

    private fun autoPrefs(context: Context) = context.getSharedPreferences(AUTO_PREFS, Context.MODE_PRIVATE)

    fun isAutoEnabled(context: Context) = autoPrefs(context).getBoolean("automatico", true)

    fun setAutoEnabled(context: Context, enabled: Boolean) {
        autoPrefs(context).edit().putBoolean("automatico", enabled).apply()
    }

    /** Hora del último respaldo automático (0 = ninguno). */
    fun lastAutoBackup(context: Context) = autoPrefs(context).getLong("autoAt", 0L)

    /** Última vez que se escribió la base de datos (el WAL cambia con cada guardado). */
    private fun dataStamp(context: Context): Long {
        val db = context.getDatabasePath(CuadernoDatabase.FILE_NAME)
        return maxOf(db.lastModified(), File(db.path + "-wal").lastModified())
    }

    /** Hace el respaldo automático si corresponde. No lanza excepciones (solo anota el error). */
    suspend fun autoBackupIfNeeded(context: Context, repo: NotebookRepository) = withContext(Dispatchers.IO) {
        if (!isAutoEnabled(context) || !autoMutex.tryLock()) return@withContext
        try {
            val prefs = autoPrefs(context)
            val lastAt = prefs.getLong("autoAt", 0L)
            if (lastAt != 0L && dataStamp(context) <= prefs.getLong("autoStamp", 0L)) return@withContext // sin cambios
            if (System.currentTimeMillis() - lastAt < AUTO_MIN_INTERVAL_MS) return@withContext
            repo.checkpointDatabase()
            DownloadsSaver.save(
                context, DownloadsSaver.stamped("Respaldo automático", "zip"), "application/zip", AUTO_SUBFOLDER,
            ) { out -> writeZip(context, out) }
            prefs.edit()
                .putLong("autoAt", System.currentTimeMillis())
                .putLong("autoStamp", dataStamp(context))
                .apply()
            DownloadsSaver.pruneOldest(context, AUTO_SUBFOLDER, keep = AUTO_KEEP)
        } catch (e: Exception) {
            Log.w(TAG, "Respaldo automático fallido", e)
        } finally {
            autoMutex.unlock()
        }
    }

    /**
     * Paso 1 de la restauración: descomprime y revisa el respaldo. Si todo está bien, deja la
     * restauración lista para aplicarse al reiniciar. Lanza una excepción con un mensaje para
     * mostrar si el archivo no sirve.
     */
    suspend fun prepareRestore(context: Context, uri: Uri) = withContext(Dispatchers.IO) {
        val tmp = File(context.filesDir, RESTORE_DIR)
        tmp.deleteRecursively()
        File(context.filesDir, RESTORE_READY).delete()
        tmp.mkdirs()
        try {
            val input = context.contentResolver.openInputStream(uri) ?: throw BackupException("No se pudo abrir el archivo.")
            var hasDb = false
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) continue
                    val name = entry.name
                    // Solo se aceptan los archivos esperados (nunca rutas como "../algo").
                    val allowed = name == DB_ENTRY || name == INFO_ENTRY ||
                        DATA_DIRS.any { d -> name.startsWith("$d/") && name.count { it == '/' } == 1 && !name.contains("..") }
                    if (!allowed) continue
                    val target = File(tmp, name)
                    if (!target.canonicalPath.startsWith(tmp.canonicalPath + File.separator)) continue
                    target.parentFile?.mkdirs()
                    target.outputStream().use { zip.copyTo(it) }
                    if (name == DB_ENTRY) hasDb = true
                }
            }
            if (!hasDb) throw BackupException("El archivo no es un respaldo de Cuaderno.")
            val version = runCatching {
                SQLiteDatabase.openDatabase(File(tmp, DB_ENTRY).path, null, SQLiteDatabase.OPEN_READONLY).use { it.version }
            }.getOrElse { throw BackupException("La base de datos del respaldo está dañada.") }
            if (version > CuadernoDatabase.VERSION) {
                throw BackupException("El respaldo es de una versión más nueva de la app. Actualiza Cuaderno primero.")
            }
            File(context.filesDir, RESTORE_READY).writeText("ok")
        } catch (e: Exception) {
            tmp.deleteRecursively()
            if (e is BackupException) throw e
            throw BackupException("No se pudo leer el respaldo.", e)
        }
    }

    /** Reinicia la app (para aplicar la restauración). */
    fun restartApp(context: Context) {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
        context.startActivity(Intent.makeRestartActivityTask(launch.component))
        Runtime.getRuntime().exit(0)
    }

    /**
     * Paso 2: si hay una restauración lista, reemplaza la base de datos y las carpetas.
     * Se llama al iniciar la app, ANTES de abrir la base de datos.
     */
    fun applyPendingRestore(context: Context) {
        val ready = File(context.filesDir, RESTORE_READY)
        val tmp = File(context.filesDir, RESTORE_DIR)
        if (!ready.exists() || !File(tmp, DB_ENTRY).exists()) {
            if (tmp.exists() && !ready.exists()) tmp.deleteRecursively() // restos de un intento a medias
            return
        }
        try {
            val db = context.getDatabasePath(CuadernoDatabase.FILE_NAME)
            db.parentFile?.mkdirs()
            File(db.path + "-wal").delete()
            File(db.path + "-shm").delete()
            File(db.path + "-journal").delete()
            File(tmp, DB_ENTRY).copyTo(db, overwrite = true)
            for (dir in DATA_DIRS) {
                val current = File(context.filesDir, dir)
                current.deleteRecursively()
                val restored = File(tmp, dir)
                if (restored.exists()) restored.renameTo(current)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Falló la restauración", e)
        } finally {
            ready.delete()
            tmp.deleteRecursively()
        }
    }
}

class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause)
