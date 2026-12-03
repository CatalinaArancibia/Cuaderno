package cl.catalina.cuaderno.ui.canvas

import android.graphics.RectF
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import cl.catalina.cuaderno.ink.ToolDefaults
import kotlin.math.roundToInt

/**
 * Menú flotante sobre (o bajo) la selección del lazo. [rect] viene en píxeles de la vista de
 * dibujo, que ocupa toda la pantalla, así que sirve directo como posición.
 */
@Composable
fun SelectionMenu(
    rect: RectF,
    favorites: List<Int>,
    canPaste: Boolean,
    onColor: (Int) -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onPaste: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    /** null = la selección no tiene escritura que convertir. */
    onConvert: (() -> Unit)? = null,
    /** null = la selección no es un único bloque de texto. */
    onEditText: (() -> Unit)? = null,
    /** null = la selección no tiene figuras cerradas (círculo, rectángulo, triángulo). */
    onFill: (() -> Unit)? = null,
    /** Crear un título del esquema con el texto de la selección (Fase 16). */
    onOutline: (() -> Unit)? = null,
    /** Enlazar la selección a una página o a una web (Fase 16). */
    onLink: (() -> Unit)? = null,
    /** Guardar la selección como sticker (Fase 17). */
    onSticker: (() -> Unit)? = null,
    /** Extraer el texto de la imagen seleccionada (Fase 18). */
    onOcr: (() -> Unit)? = null,
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    var showColors by remember { mutableStateOf(false) }
    val gap = with(LocalDensity.current) { 14.dp.toPx() }
    val margin = with(LocalDensity.current) { 8.dp.toPx() }
    // El tirador de giro está sobre el recuadro: el menú deja espacio para él.
    val rotateRoom = with(LocalDensity.current) { 44.dp.toPx() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val maxW = constraints.maxWidth.toFloat()
        val maxH = constraints.maxHeight.toFloat()
        val x = (rect.centerX() - size.width / 2f).coerceIn(margin, (maxW - size.width - margin).coerceAtLeast(margin))
        val above = rect.top - rotateRoom - gap - size.height
        val y = when {
            above > margin -> above
            rect.bottom + gap + size.height < maxH - margin -> rect.bottom + gap
            else -> margin
        }
        Surface(
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 3.dp,
            shadowElevation = 8.dp,
            modifier = Modifier
                .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                .onSizeChanged { size = it },
        ) {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    if (onConvert != null) TextButton(onClick = onConvert) { Text("Convertir a texto") }
                    if (onEditText != null) TextButton(onClick = onEditText) { Text("Editar texto") }
                    TextButton(onClick = { showColors = !showColors }) { Text("Color") }
                    if (onFill != null) TextButton(onClick = onFill) { Text("Relleno") }
                    TextButton(onClick = onCopy) { Text("Copiar") }
                    TextButton(onClick = onCut) { Text("Cortar") }
                    TextButton(onClick = onDuplicate) { Text("Duplicar") }
                    if (onOutline != null) TextButton(onClick = onOutline) { Text("Título") }
                    if (onLink != null) TextButton(onClick = onLink) { Text("Enlace") }
                    if (onSticker != null) TextButton(onClick = onSticker) { Text("Sticker") }
                    if (onOcr != null) TextButton(onClick = onOcr) { Text("Extraer texto") }
                    if (canPaste) TextButton(onClick = onPaste) { Text("Pegar") }
                    TextButton(onClick = onDelete) {
                        Text("Eliminar", color = MaterialTheme.colorScheme.error)
                    }
                }
                if (showColors) {
                    Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                        for (row in (ToolDefaults.linePalette + favorites).distinct().chunked(8)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                                for (c in row) ColorSwatch(color = c, selected = false, onClick = { onColor(c) }, size = 30.dp)
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
        }
    }
}

/** Botón "Pegar" pequeño, cuando el lazo está activo, no hay selección y hay algo copiado. */
@Composable
fun PasteChip(onPaste: () -> Unit, modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(16.dp), tonalElevation = 3.dp, shadowElevation = 6.dp, modifier = modifier) {
        TextButton(onClick = onPaste, modifier = Modifier.padding(horizontal = 4.dp)) { Text("Pegar") }
    }
}
