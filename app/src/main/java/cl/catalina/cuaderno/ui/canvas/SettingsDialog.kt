package cl.catalina.cuaderno.ui.canvas

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.sp
import cl.catalina.cuaderno.ink.AppFont
import cl.catalina.cuaderno.ink.FontCatalog
import cl.catalina.cuaderno.ui.theme.GlassIconButton
import cl.catalina.cuaderno.ui.theme.GlassPillButton
import cl.catalina.cuaderno.ui.theme.Sizes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import cl.catalina.cuaderno.ui.theme.GlassSlider
import cl.catalina.cuaderno.ui.theme.Shadows
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cl.catalina.cuaderno.ink.ToolDefaults
import cl.catalina.cuaderno.ui.theme.Cuaderno
import cl.catalina.cuaderno.ui.theme.DialogButton
import cl.catalina.cuaderno.ui.theme.GlassDialog
import cl.catalina.cuaderno.ui.theme.Radii
import cl.catalina.cuaderno.ui.theme.Spacing
import cl.catalina.cuaderno.ui.theme.Sym
import cl.catalina.cuaderno.ui.theme.SymbolIcon
import cl.catalina.cuaderno.ui.theme.glass
import kotlin.math.roundToInt

/** Ajustes de escritura, agrupados en tarjetas de vidrio. */
@Composable
fun SettingsDialog(
    tools: ToolState,
    onSmoothingChange: (Int) -> Unit,
    onAllowFingerChange: (Boolean) -> Unit,
    onShapesChange: (Boolean) -> Unit,
    onFillChange: (Boolean) -> Unit,
    onFillAlphaChange: (Float) -> Unit,
    onTextFontChange: (String) -> Unit,
    onLowLatencyChange: (Boolean) -> Unit,
    onHoverBlocksChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajustes") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(Spacing.m),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                SettingsCard("Escritura", Sym.stylus) {
                    Text(
                        "Suavizado del trazo: " + if (tools.smoothing == 0) "desactivado" else "${tools.smoothing}",
                        style = MaterialTheme.typography.labelLarge,
                        color = Cuaderno.colors.ink,
                    )
                    GlassSlider(
                        value = tools.smoothing.toFloat(),
                        onValueChange = { onSmoothingChange(it.roundToInt()) },
                        valueRange = 0f..ToolDefaults.MAX_SMOOTHING.toFloat(),
                        steps = ToolDefaults.MAX_SMOOTHING - 1,
                    )
                    Hint("Redondea pequeños temblores. Valores altos hacen que la tinta siga al lápiz con un leve retraso.")
                    SettingSwitch(
                        "Permitir dibujar con el dedo",
                        "Para usar la app sin lápiz. Cuando el lápiz está cerca, los dedos se siguen ignorando.",
                        tools.allowFingerDrawing, onAllowFingerChange,
                    )
                    SettingSwitch(
                        "Bloquear dedos con el lápiz cerca",
                        "Con el lápiz en el aire sobre la pantalla (hover), los dedos esperan. Desactívalo si el dedo tarda en responder después de usar el lápiz: la palma se sigue ignorando mientras el lápiz toca y medio segundo después.",
                        tools.hoverBlocksFingers, onHoverBlocksChange,
                    )
                    SettingSwitch(
                        "Trazo de baja latencia (experimental)",
                        "Dibuja el trazo del bolígrafo y la pluma directo en la pantalla (androidx.graphics). Desactívalo si ves parpadeos o para comparar.",
                        tools.lowLatency, onLowLatencyChange,
                    )
                    val context = androidx.compose.ui.platform.LocalContext.current
                    var reminder by remember { mutableStateOf(cl.catalina.cuaderno.ui.StylusModeReminder.isEnabled(context)) }
                    SettingSwitch(
                        "Aviso tras reiniciar la tablet",
                        "Al abrir Cuaderno después de un reinicio, recuerda pasar por TCL Notas y tocar con el lápiz: así el controlador deja de retrasar el lápiz cuando apoyas la palma o usas el dedo.",
                        reminder,
                    ) {
                        reminder = it
                        cl.catalina.cuaderno.ui.StylusModeReminder.setEnabled(context, it)
                    }
                }
                SettingsCard("Figuras", Sym.shapes) {
                    SettingSwitch(
                        "Figuras perfectas",
                        "Dibuja un círculo, rectángulo, triángulo, línea o flecha y mantén el lápiz quieto medio segundo al final.",
                        tools.shapesEnabled, onShapesChange,
                    )
                    SettingSwitch(
                        "Rellenar figuras",
                        "Los círculos, rectángulos y triángulos perfectos se rellenan con su color. " +
                            "También puedes ponerlo o quitarlo después con el lazo → Relleno.",
                        tools.shapeFill, onFillChange,
                    )
                    if (tools.shapeFill) {
                        Text(
                            "Opacidad del relleno: ${(tools.shapeFillAlpha * 100).roundToInt()} %",
                            style = MaterialTheme.typography.labelMedium,
                            color = Cuaderno.colors.ink,
                        )
                        GlassSlider(value = tools.shapeFillAlpha, onValueChange = onFillAlphaChange, valueRange = 0.05f..1f)
                    }
                }
                SettingsCard("Fuente de la escritura convertida", Sym.autoFixHigh) {
                    Hint("La usan, de partida, \"Convertir a texto\" y los textos nuevos, y \"Embellecer al escribir\" en las herramientas que no tienen fuente propia (cada lápiz la elige en su panel). En cada texto se puede cambiar después.")
                    Text(
                        "Así se verá tu letra",
                        fontFamily = fontFamilyOf(tools.textFont),
                        fontSize = 26.sp,
                        color = Cuaderno.colors.ink,
                        modifier = Modifier.padding(vertical = Spacing.s),
                    )
                    FontChooser(tools.textFont, onTextFontChange)
                }
                FontsCard()
            }
        },
        confirmButton = { DialogButton(onClick = onDismiss) { Text("Listo") } },
    )
}

@Composable
private fun SettingsCard(title: String, symbol: String, content: @Composable ColumnScope.() -> Unit) {
    val c = Cuaderno.colors
    Column(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(Radii.card), elevation = Shadows.none)
            .padding(Spacing.m),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SymbolIcon(symbol, null, tint = c.accent)
            Spacer(Modifier.width(Spacing.s))
            Text(title, style = MaterialTheme.typography.titleMedium, color = c.ink)
        }
        Spacer(Modifier.padding(top = Spacing.s))
        content()
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = Cuaderno.colors.inkMuted)
}

@Composable
private fun SettingSwitch(title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = Spacing.m)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = Cuaderno.colors.ink)
            Hint(hint)
        }
        Spacer(Modifier.width(Spacing.m))
        cl.catalina.cuaderno.ui.theme.GlassSwitch(checked, onChange)
    }
}

/**
 * Fuentes importadas: "Importar fuente" abre el selector de documentos del sistema (sin
 * permisos), la app copia el .ttf/.otf a files/fonts, comprueba que cargue y la suma a
 * "Mis fuentes". Cada una se puede eliminar (con confirmación).
 */
@Composable
private fun FontsCard() {
    val c = Cuaderno.colors
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<AppFont?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                val result = withContext(Dispatchers.IO) { FontCatalog.import(uri) }
                busy = false
                message = result.fold({ "Se agregó \"${it.displayName}\" a Mis fuentes." }, { it.message ?: "No se pudo importar la fuente." })
            }
        }
    }
    SettingsCard("Fuentes", Sym.textFields) {
        Hint("Agrega tus propias fuentes .ttf u .otf. Aparecen en el selector de fuentes, en \"Mis fuentes\", y se incluyen en la copia de seguridad.")
        Spacer(Modifier.height(Spacing.s))
        GlassPillButton(
            if (busy) "Importando…" else "Importar fuente",
            {
                picker.launch(arrayOf(
                    "font/ttf", "font/otf", "font/sfnt", "application/x-font-ttf", "application/x-font-otf",
                    "application/font-sfnt", "application/vnd.ms-opentype", "application/octet-stream",
                ))
            },
            symbol = Sym.upload,
            enabled = !busy,
        )
        message?.let { Hint(it) }
        for (f in FontCatalog.userFonts) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(f.displayName, fontFamily = fontFamilyOf(f.key), fontSize = 20.sp, color = c.ink, maxLines = 1, modifier = Modifier.weight(1f))
                GlassIconButton(Sym.delete, "Eliminar ${f.displayName}", { toDelete = f }, size = Sizes.iconButtonSmall, iconSize = Sizes.iconSmall, elevation = Shadows.none)
            }
        }
    }
    toDelete?.let { f ->
        GlassDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("¿Eliminar \"${f.displayName}\"?") },
            text = { Text("Los textos que usan esta fuente se mostrarán en Caveat.") },
            confirmButton = { DialogButton(onClick = { FontCatalog.delete(f); toDelete = null; message = null }) { Text("Eliminar") } },
            dismissButton = { DialogButton(onClick = { toDelete = null }) { Text("Cancelar") } },
        )
    }
}
