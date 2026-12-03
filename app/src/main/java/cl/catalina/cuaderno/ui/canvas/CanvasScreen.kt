package cl.catalina.cuaderno.ui.canvas

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import cl.catalina.cuaderno.ink.DrawingView

/** Pantalla del lienzo: la página para escribir y una barra flotante con las opciones de la Fase 1. */
@Composable
fun CanvasScreen(
    onOpenDiagnostics: () -> Unit,
    vm: CanvasViewModel = viewModel(),
) {
    val strokes by vm.strokes.collectAsState()
    val allowFinger by vm.allowFingerDrawing.collectAsState()
    var confirmClear by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx -> DrawingView(ctx).apply { onStrokeFinished = vm::addStroke } },
            update = { view -> view.setStrokes(strokes) },
            modifier = Modifier.fillMaxSize(),
        )

        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(top = 8.dp),
            shape = RoundedCornerShape(28.dp),
            tonalElevation = 3.dp,
            shadowElevation = 6.dp,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Icon(Icons.Filled.Create, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(6.dp))
                Text("Bolígrafo", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = { confirmClear = true }) {
                    Icon(Icons.Filled.Delete, contentDescription = "Borrar la página")
                }
                FilterChip(
                    selected = allowFinger,
                    onClick = { vm.setAllowFingerDrawing(!allowFinger) },
                    label = { Text("Dibujar con el dedo") },
                )
                IconButton(onClick = onOpenDiagnostics) {
                    Icon(Icons.Filled.Info, contentDescription = "Diagnóstico del lápiz")
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("¿Borrar la página?") },
            text = { Text("Se eliminarán todos los trazos. Esta acción no se puede deshacer todavía.") },
            confirmButton = {
                TextButton(onClick = { vm.clearPage(); confirmClear = false }) { Text("Borrar") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancelar") } },
        )
    }
}
