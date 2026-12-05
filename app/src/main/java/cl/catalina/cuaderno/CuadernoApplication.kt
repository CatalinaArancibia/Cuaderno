package cl.catalina.cuaderno

import android.app.Application
import cl.catalina.cuaderno.data.NotebookRepository
import cl.catalina.cuaderno.data.db.CuadernoDatabase
import cl.catalina.cuaderno.ink.FontCatalog
import cl.catalina.cuaderno.ink.ImageCache
import kotlinx.coroutines.launch
import cl.catalina.cuaderno.recognition.HandwritingRecognizer
import cl.catalina.cuaderno.search.IndexWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Clase Application: Android la crea una vez al iniciar el proceso, antes que cualquier pantalla.
 * Aquí viven los objetos únicos de la app (base de datos y repositorio). Es una forma simple
 * de "inyección de dependencias" sin librerías: los ViewModels los piden a esta clase.
 */
class CuadernoApplication : Application() {

    /** Ámbito de corrutinas que dura lo mismo que la app (para el guardado en segundo plano). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database: CuadernoDatabase by lazy { CuadernoDatabase.build(this) }

    val repository: NotebookRepository by lazy { NotebookRepository(this, database, appScope) }

    /** Stickers y plantillas propias (Fase 17). */
    val extras: cl.catalina.cuaderno.data.StickerTemplateStore by lazy {
        cl.catalina.cuaderno.data.StickerTemplateStore(this, database, repository)
    }

    /** Reconocimiento de escritura (ML Kit); el modelo de español se descarga una sola vez. */
    val recognizer: HandwritingRecognizer by lazy { HandwritingRecognizer() }

    override fun onCreate() {
        super.onCreate()
        // Si se pidió restaurar un respaldo, se cambian los archivos antes de abrir la base de datos.
        cl.catalina.cuaderno.export.BackupManager.applyPendingRestore(this)
        FontCatalog.init(this)
        ImageCache.init(this)
        // Limpieza de imágenes que ya no se usan (en segundo plano, sin demorar el inicio).
        appScope.launch { runCatching { repository.cleanUnusedImages() } }
        appScope.launch { runCatching { repository.cleanUnusedAudio() } }
        // Portadas incluidas en la app (assets/portadas) → galería "Mis imágenes", una sola vez.
        appScope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { repository.files.seedDefaultCovers() } }
        // Indexa lo que haya quedado pendiente (p. ej., páginas editadas antes de cerrar la app).
        IndexWorker.schedule(this, delaySeconds = 10)
    }
}
