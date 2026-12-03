package cl.catalina.cuaderno

import android.content.Context
import android.os.Bundle
import android.view.MotionEvent
import androidx.activity.ComponentActivity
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
import cl.catalina.cuaderno.input.InputLog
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
        setContentView(
            FrameLayout(this).apply {
                addView(canvas, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                addView(
                    ComposeTouchProbe(this@MainActivity).apply { addView(ui, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)) },
                    FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT),
                )
            },
        )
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
            onOpenNotebook = { notebookId = it },
            onOpenSearchResult = { nb, page, q ->
                startPageId = page
                highlightQuery = q
                notebookId = nb
            },
            onOpenDiagnostics = { showDiagnostics = true },
        )
    }
}

private const val NO_NOTEBOOK = -1L

/**
 * Diagnóstico temporal: envuelve la capa de Compose y anota en el registro (InputLog) cada toque
 * que Compose se queda o rechaza. Si Compose se queda un toque, Android le sigue mandando a Compose
 * los punteros que lleguen después (por ejemplo, el lápiz) en vez de al lienzo que está debajo.
 */
private class ComposeTouchProbe(context: Context) : FrameLayout(context) {
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val handled = super.dispatchTouchEvent(ev)
        val a = ev.actionMasked
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) {
            InputLog.canvas(ev.eventTime) {
                val i = ev.actionIndex
                "Compose ${if (handled) "SE QUEDÓ" else "no tomó"} ${MotionEvent.actionToString(a).removePrefix("ACTION_")}" +
                    " id=${ev.getPointerId(i)} ${InputLog.tool(ev.getToolType(i))}"
            }
        }
        return handled
    }
}
