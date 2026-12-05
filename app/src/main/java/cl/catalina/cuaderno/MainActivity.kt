package cl.catalina.cuaderno

import android.os.Bundle
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import kotlinx.coroutines.launch
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ComposeView
import cl.catalina.cuaderno.ink.DrawingView
import cl.catalina.cuaderno.ui.canvas.LocalDrawingView
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import cl.catalina.cuaderno.input.PalmRejection
import cl.catalina.cuaderno.input.StylusInput
import cl.catalina.cuaderno.ui.canvas.EditorScreen
import cl.catalina.cuaderno.ui.diagnostics.DiagnosticsScreen
import cl.catalina.cuaderno.ui.library.LibraryScreen
import cl.catalina.cuaderno.ui.theme.CuadernoTheme

/**
 * Única Activity de la app. Además de mostrar la UI de Compose, intercepta todos los eventos
 * táctiles y de hover de la ventana y los pasa a [StylusInput] antes que nadie.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // El lienzo es una View nativa DEBAJO de la capa de Compose (no dentro de ella).
        // Así cada puntero lo reparte el propio Android (ViewGroup divide los eventos por puntero):
        // los toques sobre botones de Compose van a Compose, y todos los demás (la palma, el lápiz)
        // llegan directo al lienzo, sin pasar por el sistema de gestos de Compose.
        val canvas = DrawingView(this).apply { visibility = View.INVISIBLE }
        val ui = ComposeView(this).apply {
            setContent {
                CompositionLocalProvider(LocalDrawingView provides canvas) {
                    CuadernoTheme { AppRoot() }
                }
            }
        }
        // Capa transparente sobre la ventana donde androidx.graphics dibuja el trazo en curso
        // directo en pantalla (baja latencia). No recibe toques: pasan al lienzo de abajo.
        val inkSurface = android.view.SurfaceView(this).apply {
            setZOrderOnTop(true)
            holder.setFormat(android.graphics.PixelFormat.TRANSLUCENT)
            isClickable = false
            isFocusable = false
        }
        val root = FrameLayout(this).apply {
            addView(canvas, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(inkSurface, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(ui, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
        setContentView(root)
        // Bienvenida (el gato que asoma desde abajo), encima de todo y solo al abrir la app.
        if (savedInstanceState == null) cl.catalina.cuaderno.ui.SplashOverlay.attach(this, root)
        canvas.attachLowLatency(inkSurface)
    }

    /**
     * Al salir de la app (o ir a otra), respaldo automático en Descargas/Cuaderno/Respaldos
     * automáticos si hubo cambios y pasaron 10 min desde el anterior (ver BackupManager).
     */
    override fun onStop() {
        super.onStop()
        val app = application as CuadernoApplication
        app.appScope.launch {
            cl.catalina.cuaderno.export.BackupManager.autoBackupIfNeeded(app, app.repository)
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        StylusInput.dispatch(ev)
        val action = ev.actionMasked
        if ((action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) &&
            PalmRejection.isStylusTool(ev.getToolType(ev.actionIndex))
        ) {
            // Entrega los eventos del lápiz apenas llegan, sin esperar al siguiente cuadro:
            // reduce la latencia y aumenta las muestras por segundo.
            window.decorView.requestUnbufferedDispatch(ev)
        }
        return super.dispatchTouchEvent(ev)
    }

    // Por aquí llegan los eventos de hover (lápiz cerca sin tocar) y otros no táctiles.
    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        StylusInput.dispatch(ev)
        return super.dispatchGenericMotionEvent(ev)
    }
}

/**
 * Navegación de la app: biblioteca → editor de un cuaderno, y la pantalla de diagnóstico.
 * Es un simple "estado guardable" (sobrevive a la rotación) en vez de una librería de navegación.
 */
@Composable
fun AppRoot() {
    var notebookId by rememberSaveable { mutableLongStateOf(NO_NOTEBOOK) }
    // Al abrir un resultado de búsqueda: página a mostrar y texto a resaltar (se usan una vez).
    var startPageId by rememberSaveable { mutableLongStateOf(NO_NOTEBOOK) }
    var highlightQuery by rememberSaveable { mutableStateOf("") }
    var showDiagnostics by rememberSaveable { mutableStateOf(false) }
    // El mismo ViewModel que usa el editor (vive con la Activity): al tocar un cuaderno se empieza
    // a leer de inmediato, en paralelo con el armado de la pantalla del editor (antes esperaba a
    // que el editor se compusiera, ~170 ms más de espera al entrar).
    val editorVm: cl.catalina.cuaderno.ui.canvas.EditorViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    when {
        showDiagnostics -> DiagnosticsScreen(onBack = { showDiagnostics = false })
        notebookId != NO_NOTEBOOK -> EditorScreen(
            notebookId = notebookId,
            startPageId = startPageId.takeIf { it != NO_NOTEBOOK },
            highlightQuery = highlightQuery,
            onStartConsumed = { startPageId = NO_NOTEBOOK; highlightQuery = "" },
            onBack = { notebookId = NO_NOTEBOOK },
            onOpenDiagnostics = { showDiagnostics = true },
        )
        else -> LibraryScreen(
            onOpenNotebook = {
                editorVm.open(it)
                notebookId = it
            },
            onPrefetchNotebook = { editorVm.open(it) },
            onOpenSearchResult = { nb, page, q ->
                editorVm.open(nb, page, q)
                startPageId = page
                highlightQuery = q
                notebookId = nb
            },
            onOpenDiagnostics = { showDiagnostics = true },
        )
    }
    // Tras reiniciar: recuerda activar el modo rápido del lápiz pasando por TCL Notas.
    cl.catalina.cuaderno.ui.StylusModeReminderDialog()
}

private const val NO_NOTEBOOK = -1L

