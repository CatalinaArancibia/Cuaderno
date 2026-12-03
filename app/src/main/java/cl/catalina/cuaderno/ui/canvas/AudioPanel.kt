package cl.catalina.cuaderno.ui.canvas

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private fun mmss(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

/**
 * Panel de grabación (Fase 19): grabar/detener, lista de grabaciones del cuaderno, reproducir,
 * pausar y adelantar. Con el panel abierto, tocar un trazo con el dedo salta a ese momento.
 */
@Composable
fun AudioPanel(
    state: EditorViewModel.AudioUi,
    onRecord: () -> Unit,
    onStop: () -> Unit,
    onPlay: (Long) -> Unit,
    onPause: () -> Unit,
    onSeek: (Int) -> Unit,
    onDelete: (Long) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
        modifier = modifier.widthIn(max = 640.dp).blockTouches(),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.recording) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(Color(0xFFE53935)))
                    Spacer(Modifier.width(8.dp))
                    Text("Grabando  ${mmss(state.recordElapsedMs)}", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.weight(1f))
                    FilledTonalButton(onClick = onStop) { Text("Detener") }
                } else {
                    FilledTonalButton(onClick = onRecord) { Text("● Grabar") }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (state.recordings.isEmpty()) "Graba mientras escribes; al reproducir se resaltan los trazos."
                        else "Toca un trazo con el dedo para oír ese momento.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
                TextButton(onClick = onClose) { Text("Cerrar") }
            }
            if (state.recordings.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    state.recordings.forEachIndexed { i, r ->
                        var menu by remember { mutableStateOf(false) }
                        Box {
                            FilterChip(
                                selected = r.id == state.selectedId,
                                onClick = { if (r.id == state.selectedId && state.playing) onPause() else onPlay(r.id) },
                                label = { Text("${if (r.id == state.selectedId && state.playing) "❚❚" else "▶"}  ${i + 1} · ${mmss(r.durationMs)}") },
                                modifier = Modifier.padding(end = 6.dp),
                            )
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text("Eliminar grabación") }, onClick = { menu = false; onDelete(r.id) })
                            }
                        }
                        if (r.id == state.selectedId) TextButton(onClick = { menu = true }) { Text("⋮") }
                    }
                }
                val sel = state.recordings.firstOrNull { it.id == state.selectedId }
                if (sel != null) {
                    val dur = state.durationMs.takeIf { it > 0 } ?: sel.durationMs.toInt()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(mmss(state.positionMs.toLong()), style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = state.positionMs.toFloat().coerceIn(0f, dur.toFloat().coerceAtLeast(1f)),
                            onValueChange = { onSeek(it.toInt()) },
                            valueRange = 0f..dur.toFloat().coerceAtLeast(1f),
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                        )
                        Text(mmss(dur.toLong()), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
