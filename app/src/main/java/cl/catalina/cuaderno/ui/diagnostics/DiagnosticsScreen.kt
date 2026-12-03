package cl.catalina.cuaderno.ui.diagnostics

import android.os.Build
import android.view.MotionEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cl.catalina.cuaderno.input.InputLog
import cl.catalina.cuaderno.input.StylusInput
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Pantalla de diagnóstico: muestra en vivo lo que reporta el hardware para cada puntero.
 * Los datos vienen directo de la ventana (StylusInput), no de Compose, así se ven también
 * los eventos de hover y los botones del lápiz.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val state = remember { DiagnosticsState() }
    DisposableEffect(Unit) {
        val listener: (MotionEvent) -> Unit = state::onEvent
        StylusInput.addListener(listener)
        InputLog.recording = true // el registro de texto solo corre con esta pantalla abierta…
        onDispose {
            StylusInput.removeListener(listener)
            InputLog.recording = InputLog.recordInEditor // …salvo que se pida también en el editor
        }
    }
    // El registro se lee como máximo 10 veces por segundo, y solo se copia si cambió.
    val log = remember { InputLogView() }
    LaunchedEffect(Unit) {
        var seenLog = -1L
        var seenLatency = -1L
        while (true) {
            if (InputLog.version != seenLog) {
                seenLog = InputLog.version
                log.lines = InputLog.snapshot()
            }
            if (InputLog.latencyVersion != seenLatency) {
                seenLatency = InputLog.latencyVersion
                log.latencies = InputLog.latencySnapshot()
                log.notDrawn = InputLog.strokesNotDrawn
            }
            delay(100)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Diagnóstico del lápiz") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                actions = {
                    IconButton(onClick = state::clearTrail) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Limpiar rastro")
                    }
                },
            )
        },
    ) { padding ->
        BoxWithConstraints(Modifier.padding(padding).fillMaxSize()) {
            if (maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize()) {
                    TouchArea(state, Modifier.weight(1f).fillMaxHeight())
                    InfoPanel(state, log, Modifier.width(420.dp).fillMaxHeight())
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    TouchArea(state, Modifier.weight(1f).fillMaxWidth())
                    InfoPanel(state, log, Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

private val StylusColor = Color(0xFF1565C0)
private val EraserColor = Color(0xFFD84315)
private val FingerColor = Color(0xFF2E7D32)
private val OtherColor = Color(0xFF6A1B9A)

private fun colorFor(toolType: Int) = when (toolType) {
    MotionEvent.TOOL_TYPE_STYLUS -> StylusColor
    MotionEvent.TOOL_TYPE_ERASER -> EraserColor
    MotionEvent.TOOL_TYPE_FINGER -> FingerColor
    else -> OtherColor
}

/** Zona para tocar: dibuja el rastro del lápiz y un círculo por cada puntero (tamaño = touchMajor). */
@Composable
private fun TouchArea(state: DiagnosticsState, modifier: Modifier) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier
            .background(Color(0xFFFAF8F3))
            .onGloballyPositioned { origin = it.positionInWindow() },
    ) {
        Text(
            "Toca aquí con el lápiz, el dedo y la palma.\nAzul = lápiz · Naranjo = borrador · Verde = dedo",
            style = MaterialTheme.typography.bodySmall,
            color = Color.Gray,
            modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
        )
        Canvas(Modifier.fillMaxSize()) {
            // Rastro del lápiz: más grueso con más presión; gris claro si es hover.
            val trail = state.trail
            for (k in 1 until trail.size) {
                val a = trail[k - 1]
                val b = trail[k]
                if (b.newSegment) continue
                drawLine(
                    color = if (b.hover) Color(0x33000000) else StylusColor,
                    start = Offset(a.x - origin.x, a.y - origin.y),
                    end = Offset(b.x - origin.x, b.y - origin.y),
                    strokeWidth = if (b.hover) 1.dp.toPx() else (0.5f + 4f * b.pressure).dp.toPx(),
                )
            }
            val snap = state.snapshot ?: return@Canvas
            if (!snap.active) return@Canvas
            for (p in snap.pointers) {
                val c = colorFor(p.toolType)
                val center = Offset(p.x - origin.x, p.y - origin.y)
                val r = (p.touchMajor / 2f).coerceAtLeast(10.dp.toPx())
                if (snap.isHover) {
                    drawCircle(c, r, center, style = Stroke(2.dp.toPx()))
                } else {
                    drawCircle(c.copy(alpha = 0.25f), r, center)
                    drawCircle(c, r, center, style = Stroke(2.dp.toPx()))
                }
            }
        }
    }
}

@Composable
private fun InfoPanel(state: DiagnosticsState, log: InputLogView, modifier: Modifier) {
    val snap = state.snapshot
    val mono = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp)
    Column(
        modifier
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
    ) {
        LatencySection(log, mono)
        Spacer(Modifier.height(8.dp))
        Section("Evento")
        if (snap == null) {
            Text("Esperando eventos…", style = mono)
        } else {
            Text(
                buildString {
                    appendLine("acción:     ${actionName(snap.action)}")
                    appendLine("botones:    ${buttonStateNames(snap.buttonState)}")
                    appendLine("históricos: ${snap.historySize} en este evento")
                    append("muestras/s: ${state.samplesPerSecond}")
                },
                style = mono,
            )
            Spacer(Modifier.height(8.dp))
            Section("Rechazo de palma")
            Text(snap.palmStatus, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            Section("Punteros (${snap.pointers.size})")
            for (p in snap.pointers) {
                Text(
                    String.format(
                        Locale.US,
                        "#%d %s\n  x=%.1f  y=%.1f\n  presión=%.3f\n  touchMajor=%.1f  touchMinor=%.1f  size=%.3f\n" +
                            "  inclinación=%.1f°  orientación=%.1f°  distancia=%.2f",
                        p.id, toolTypeName(p.toolType), p.x, p.y, p.pressure,
                        p.touchMajor, p.touchMinor, p.size,
                        Math.toDegrees(p.tiltRad.toDouble()), Math.toDegrees(p.orientationRad.toDouble()), p.distance,
                    ),
                    style = mono,
                    color = colorFor(p.toolType),
                )
                Spacer(Modifier.height(4.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Section("Dispositivos de entrada vistos")
        Text("${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", style = mono)
        for (d in state.devices.values) Text(d, style = mono)
        Spacer(Modifier.height(8.dp))
        Section("Registro (sin MOVE, el más reciente arriba)")
        for (line in state.log) Text(line, style = mono, maxLines = 1)
        Spacer(Modifier.height(8.dp))
        InputLogSection(log, mono)
    }
}

/** Lo que la pantalla muestra de [InputLog], copiado cada 100 ms como máximo. */
private class InputLogView {
    var lines by mutableStateOf<List<String>>(emptyList())
    var latencies by mutableStateOf<List<InputLog.Latency>>(emptyList())
    var notDrawn by mutableIntStateOf(0)
}

@Composable
private fun LatencySection(log: InputLogView, mono: androidx.compose.ui.text.TextStyle) {
    Section("Latencia del lápiz (medida en el editor)")
    val list = log.latencies
    val last = list.lastOrNull()
    if (last == null) {
        Text(
            "Escribe unos trazos en un cuaderno y vuelve aquí.\n" +
                "Mide desde que el lápiz toca la pantalla (event.eventTime del DOWN) hasta el primer " +
                "onDraw del lienzo que ya muestra ese punto.",
            style = MaterialTheme.typography.bodySmall,
        )
    } else {
        Text(
            "latencia del primer punto: ${last.totalMs} ms",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (last.totalMs > 50) EraserColor else FingerColor,
        )
        val recent = list.takeLast(10)
        Text(
            buildString {
                appendLine("  entrega del sistema (toque → app): ${last.deliveryMs} ms")
                appendLine("  dentro de la app (app → onDraw):   ${last.appMs} ms")
                appendLine("últimos ${recent.size}: promedio ${recent.map { it.totalMs }.average().toLong()} ms · máx ${recent.maxOf { it.totalMs }} ms")
                append("detalle (ms, el último a la derecha): ${recent.joinToString(" ") { it.totalMs.toString() }}")
            },
            style = mono,
        )
    }
    if (log.notDrawn > 0) {
        Text("toques del lápiz en el lienzo sin primer punto dibujado: ${log.notDrawn}", style = mono, color = EraserColor)
    }
    TextButton(onClick = InputLog::clearLatency) { Text("Reiniciar mediciones") }
}

@Composable
private fun InputLogSection(log: InputLogView, mono: androidx.compose.ui.text.TextStyle) {
    Section("Secuencia de entrada (ventana y lienzo, la más reciente arriba)")
    var inEditor by remember { mutableStateOf(InputLog.recordInEditor) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "Registrar también en el editor (para depurar; apágalo al terminar)",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = inEditor, onCheckedChange = {
            inEditor = it
            InputLog.recordInEditor = it
        })
    }
    TextButton(onClick = InputLog::clear) { Text("Borrar registro") }
    if (log.lines.isEmpty()) Text("Sin eventos todavía.", style = mono)
    for (line in log.lines.asReversed()) Text(line, style = mono, maxLines = 2)
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    HorizontalDivider(Modifier.padding(vertical = 4.dp))
}
