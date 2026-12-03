package cl.catalina.cuaderno.ui.canvas

import cl.catalina.cuaderno.ui.theme.GlassDialog
import cl.catalina.cuaderno.ui.theme.DialogButton
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import cl.catalina.cuaderno.ink.PageGeometry
import cl.catalina.cuaderno.ink.PaperColor
import cl.catalina.cuaderno.ink.PaperRenderer
import cl.catalina.cuaderno.ink.PaperSpec
import cl.catalina.cuaderno.ink.PaperType

/** Miniatura de una hoja (la esquina superior de una página real, a escala). */
@Composable
fun PaperThumbnail(paper: PaperSpec, selected: Boolean, modifier: Modifier = Modifier) {
    val paint = remember { Paint() }
    val shape = RoundedCornerShape(6.dp)
    Canvas(
        modifier
            .clip(shape)
            .border(
                if (selected) 3.dp else 1.dp,
                if (selected) MaterialTheme.colorScheme.primary else Color(0x33000000),
                shape,
            ),
    ) {
        drawRect(Color(paper.color.argb))
        drawIntoCanvas { c ->
            val nc = c.nativeCanvas
            nc.save()
            // Muestra un tercio del ancho de la página, para que el patrón se aprecie.
            if (paper.type.fullPagePreview) {
                // Hojas de página completa (pentagrama, Cornell, semanal): se ve la hoja entera.
                val s = minOf(size.width / PageGeometry.WIDTH, size.height / PageGeometry.HEIGHT)
                nc.scale(s, s)
            } else {
                val s = size.width / (PageGeometry.WIDTH / 3f)
                nc.scale(s, s)
                nc.translate(0f, -40f)
            }
            PaperRenderer.drawPattern(nc, paper, paint)
            nc.restore()
        }
    }
}

/** Selector de tipo y color de hoja (lo usan el editor y el diálogo de cuaderno nuevo). */
@Composable
fun PaperPicker(paper: PaperSpec, onChange: (PaperSpec) -> Unit) {
    Column {
        Text("Tipo", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()),
        ) {
            for (t in PaperType.entries) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    PaperThumbnail(
                        PaperSpec(t, paper.color),
                        selected = t == paper.type,
                        modifier = Modifier.size(56.dp, 72.dp).clickable { onChange(paper.copy(type = t)) },
                    )
                    Text(t.label, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Color del papel", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (c in PaperColor.entries) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    PaperThumbnail(
                        PaperSpec(paper.type, c),
                        selected = c == paper.color,
                        modifier = Modifier.size(56.dp, 40.dp).clickable { onChange(paper.copy(color = c)) },
                    )
                    Text(c.label, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

/** Diálogo del editor: cambiar la hoja de esta página o de todo el cuaderno. */
@Composable
fun PaperDialog(
    current: PaperSpec,
    onApplyToPage: (PaperSpec) -> Unit,
    onApplyToNotebook: (PaperSpec) -> Unit,
    onDismiss: () -> Unit,
) {
    var paper by remember { mutableStateOf(current) }
    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tipo de hoja") },
        text = { PaperPicker(paper) { paper = it } },
        confirmButton = {
            Row {
                DialogButton(onClick = { onApplyToPage(paper) }) { Text("Solo esta página") }
                DialogButton(onClick = { onApplyToNotebook(paper) }) { Text("Todo el cuaderno") }
            }
        },
        dismissButton = { DialogButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
