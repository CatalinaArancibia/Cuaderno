package cl.catalina.cuaderno.ui.canvas

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import cl.catalina.cuaderno.ink.DrawingView
import cl.catalina.cuaderno.ink.ToolDefaults
import cl.catalina.cuaderno.ink.model.InkTool

/** Pantalla del lienzo: la página y la barra de herramientas flotante. */
@Composable
fun CanvasScreen(
    onOpenDiagnostics: () -> Unit,
    vm: CanvasViewModel = viewModel(),
) {
    val page by vm.page.collectAsState()
    val tools by vm.tools.collectAsState()
    var showPanel by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var drawingView by remember { mutableStateOf<DrawingView?>(null) }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                DrawingView(ctx).apply {
                    onStrokeFinished = vm::addStroke
                    onStrokesErased = vm::eraseStrokes
                    onUndoGesture = vm::undo
                    onRedoGesture = vm::redo
                }.also { drawingView = it }
            },
            update = { view ->
                view.currentStyle = tools.currentStrokeStyle
                view.smoothing = tools.smoothing
                view.eraserSelected = tools.eraserSelected
                view.eraserMode = tools.eraserMode
                view.eraserSizeDp = tools.eraserSizeDp
                view.setStrokes(page.strokes)
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Capa transparente que cierra el panel al tocar fuera de él.
        if (showPanel) {
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) { detectTapGestures { showPanel = false } },
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(top = 8.dp),
        ) {
            Toolbar(
                tools = tools,
                canUndo = page.canUndo,
                canRedo = page.canRedo,
                onUndo = vm::undo,
                onRedo = vm::redo,
                onToolClick = { tool ->
                    // Tocar la herramienta ya elegida abre/cierra su panel, como en GoodNotes.
                    if (!tools.eraserSelected && tool == tools.currentTool) showPanel = !showPanel
                    else vm.selectTool(tool)
                },
                onEraserClick = {
                    if (tools.eraserSelected) showPanel = !showPanel else vm.selectEraser()
                },
                onStyleClick = { showPanel = !showPanel },
                onFavoriteClick = { vm.setColor(it) },
                onFavoriteLongClick = { vm.pinFavorite(it) },
                onClearPage = { vm.clearPage() },
                onFitPage = { drawingView?.resetZoom() },
                onOpenSettings = { showSettings = true },
                onOpenDiagnostics = onOpenDiagnostics,
            )
            if (showPanel && tools.eraserSelected) {
                Spacer(Modifier.height(8.dp))
                EraserOptionsPanel(
                    tools = tools,
                    onModeChange = vm::setEraserMode,
                    onSizeChange = vm::setEraserSize,
                )
            } else if (showPanel) {
                Spacer(Modifier.height(8.dp))
                ToolOptionsPanel(
                    tools = tools,
                    onWidthChange = vm::setWidth,
                    onColorChange = vm::setColor,
                    onPinFavorite = vm::pinFavorite,
                    onNibAngleChange = vm::setNibAngle,
                )
            }
        }
    }

    if (showSettings) {
        SettingsDialog(
            tools = tools,
            onSmoothingChange = vm::setSmoothing,
            onAllowFingerChange = vm::setAllowFingerDrawing,
            onDismiss = { showSettings = false },
        )
    }
}

@Composable
private fun Toolbar(
    tools: ToolState,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToolClick: (InkTool) -> Unit,
    onEraserClick: () -> Unit,
    onStyleClick: () -> Unit,
    onFavoriteClick: (Int) -> Unit,
    onFavoriteLongClick: (Int) -> Unit,
    onClearPage: () -> Unit,
    onFitPage: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDiagnostics: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(28.dp),
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .horizontalScroll(rememberScrollState()) // por si la pantalla es angosta
                .padding(horizontal = 6.dp, vertical = 2.dp)
                .height(52.dp),
        ) {
            IconButton(onClick = onUndo, enabled = canUndo) { Icon(ToolIcons.Undo, "Deshacer") }
            IconButton(onClick = onRedo, enabled = canRedo) { Icon(ToolIcons.Redo, "Rehacer") }
            ToolbarDivider()

            for (tool in InkTool.entries) {
                val selected = !tools.eraserSelected && tool == tools.currentTool
                IconButton(
                    onClick = { onToolClick(tool) },
                    modifier = Modifier
                        .padding(horizontal = 1.dp)
                        .clip(CircleShape)
                        .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent),
                ) {
                    Icon(
                        ToolIcons.forTool(tool),
                        contentDescription = ToolDefaults.displayName(tool),
                        tint = Color(tools.styleOf(tool).color),
                    )
                }
            }
            IconButton(
                onClick = onEraserClick,
                modifier = Modifier
                    .padding(horizontal = 1.dp)
                    .clip(CircleShape)
                    .background(
                        if (tools.eraserSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                    ),
            ) {
                Icon(ToolIcons.Eraser, contentDescription = "Borrador")
            }
            ToolbarDivider()

            // Color y grosor actuales: abre el panel.
            val current = tools.styleOf(tools.currentTool)
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .pointerInput(Unit) { detectTapGestures { onStyleClick() } },
                contentAlignment = Alignment.Center,
            ) {
                val range = ToolDefaults.widthRange(tools.currentTool)
                val frac = (current.width - range.start) / (range.endInclusive - range.start)
                Box(
                    Modifier
                        .size((10 + 20 * frac).dp)
                        .clip(CircleShape)
                        .background(Color(current.color)),
                )
            }
            Spacer(Modifier.width(4.dp))
            for ((slot, c) in tools.favorites.withIndex()) {
                Box(Modifier.padding(horizontal = 3.dp)) {
                    ColorSwatch(
                        color = c,
                        selected = c == current.color,
                        onClick = { onFavoriteClick(c) },
                        onLongClick = { onFavoriteLongClick(slot) },
                        size = 28.dp,
                    )
                }
            }
            ToolbarDivider()

            Box {
                IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, "Más opciones") }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("Ajustar página a la pantalla") }, onClick = { menuOpen = false; onFitPage() })
                    DropdownMenuItem(text = { Text("Borrar página") }, onClick = { menuOpen = false; onClearPage() })
                    DropdownMenuItem(text = { Text("Ajustes") }, onClick = { menuOpen = false; onOpenSettings() })
                    DropdownMenuItem(
                        text = { Text("Diagnóstico del lápiz") },
                        onClick = { menuOpen = false; onOpenDiagnostics() },
                    )
                }
            }
        }
    }
}

@Composable
private fun ToolbarDivider() {
    VerticalDivider(Modifier.height(28.dp).padding(horizontal = 4.dp))
}
