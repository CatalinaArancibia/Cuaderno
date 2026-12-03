package cl.catalina.cuaderno

import android.app.Application
import android.content.pm.ApplicationInfo
import android.os.StrictMode
import cl.catalina.cuaderno.data.NotebookRepository
import cl.catalina.cuaderno.data.db.CuadernoDatabase
import cl.catalina.cuaderno.ink.FontCatalog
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

    /** Reconocimiento de escritura (ML Kit); el modelo de español se descarga una sola vez. */
    val recognizer: HandwritingRecognizer by lazy { HandwritingRecognizer() }

    override fun onCreate() {
        super.onCreate()
        enableStrictModeInDebug()
        FontCatalog.init(this)
        // Indexa lo que haya quedado pendiente (p. ej., páginas editadas antes de cerrar la app).
        IndexWorker.schedule(this, delaySeconds = 10)
    }

    /**
     * Solo en la versión debug: StrictMode avisa si el hilo principal lee/escribe disco o usa la red
     * (lo que congelaría el lápiz). Aviso = borde rojo que parpadea en la pantalla + línea en Logcat
     * con la etiqueta "StrictMode" y el lugar exacto del código.
     */
    private fun enableStrictModeInDebug() {
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectDiskReads()
                .detectDiskWrites()
                .detectNetwork()
                .penaltyLog()
                .penaltyFlashScreen()
                .build(),
        )
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder()
                .detectLeakedSqlLiteObjects()
                .detectLeakedClosableObjects()
                .penaltyLog()
                .build(),
        )
    }
}
