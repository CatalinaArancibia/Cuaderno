package cl.catalina.cuaderno.ui.canvas

import cl.catalina.cuaderno.ink.model.StickyShape
import android.content.Context
import cl.catalina.cuaderno.ink.EraserMode
import cl.catalina.cuaderno.ink.FontCatalog
import cl.catalina.cuaderno.ink.ToolDefaults
import cl.catalina.cuaderno.ink.ToolSelection
import cl.catalina.cuaderno.ink.model.InkTool
import cl.catalina.cuaderno.ink.model.LineStyle
import cl.catalina.cuaderno.ink.model.StrokeStyle

/** Color y grosor recordados de una herramienta. */
data class ToolStyle(val color: Int, val width: Float)

/** Toda la configuración de herramientas y ajustes de escritura. */
data class ToolState(
    /** Qué está elegido en la barra. */
    val selection: ToolSelection,
    /** Última herramienta de tinta (se recuerda aunque esté elegido el borrador o la línea). */
    val currentTool: InkTool,
    val styles: Map<InkTool, ToolStyle>,
    /**
     * 5 colores favoritos POR HERRAMIENTA (clave: nombre de la herramienta de tinta, "line" o
     * "tape"). Las que no tienen favoritos propios usan los de [defaultFavoritesFor].
     */
    val favoritesByKey: Map<String, List<Int>>,
    /** Favoritos comunes (los de antes del rediseño): base para las herramientas de tinta. */
    val baseFavorites: List<Int>,
    /** Uso reciente de las casillas de favoritos, por clave (la más reciente primero). */
    val favoriteRecency: Map<String, List<Int>> = emptyMap(),
    val nibAngleDeg: Float,
    val smoothing: Int,
    val allowFingerDrawing: Boolean,
    val eraserMode: EraserMode,
    /** Diámetro del círculo del borrador, en dp de pantalla. */
    val eraserSizeDp: Float,
    /** Línea divisoria. */
    val line: ToolStyle,
    val lineStyle: LineStyle,
    /** Figuras perfectas al mantener el lápiz quieto. */
    val shapesEnabled: Boolean,
    /** Fuente general: valor inicial de "Convertir a texto" y de los textos nuevos (clave de FontCatalog). */
    val textFont: String,
    /** "Embellecer al escribir" POR HERRAMIENTA de tinta (cada lápiz recuerda si lo usa). */
    val beautifyByTool: Map<InkTool, Boolean> = emptyMap(),
    /** Fuente con que embellece cada herramienta (si no tiene, usa [textFont]). */
    val beautifyFontByTool: Map<InkTool, String> = emptyMap(),
    /** Cinta adhesiva (color y alto de la tira). */
    val tape: ToolStyle = ToolStyle(ToolDefaults.tapePalette[0], ToolDefaults.DEFAULT_TAPE_WIDTH),
    /** Relleno de las figuras perfectas cerradas, y su opacidad. */
    val shapeFill: Boolean = false,
    val shapeFillAlpha: Float = ToolDefaults.DEFAULT_FILL_ALPHA,
    /** Post-it: color y ancho con que se crea (en ToolStyle.width), y su forma. */
    val sticky: ToolStyle = ToolStyle(ToolDefaults.pastelPalette[3], ToolDefaults.DEFAULT_STICKY_SIZE),
    val stickyShape: StickyShape = StickyShape.SQUARE,
    /** Trazo de baja latencia con androidx.graphics (experimental). */
    val lowLatency: Boolean = true,
    /** El lápiz en hover deja los dedos en espera (rechazo de palma más estricto). */
    val hoverBlocksFingers: Boolean = true,
) {
    /** ¿Embellece la herramienta [tool]? */
    fun beautifyOn(tool: InkTool): Boolean = beautifyByTool[tool] == true

    /** Fuente con que embellece la herramienta [tool]. */
    fun beautifyFontOf(tool: InkTool): String = beautifyFontByTool[tool] ?: textFont

    /** "Embellecer al escribir" de la herramienta de tinta actual (lo que muestra la repisa). */
    val beautify: Boolean get() = beautifyOn(currentTool)

    fun withBeautify(tool: InkTool, on: Boolean) = copy(beautifyByTool = beautifyByTool + (tool to on))
    fun withBeautifyFont(tool: InkTool, font: String) = copy(beautifyFontByTool = beautifyFontByTool + (tool to font))

    val eraserSelected: Boolean get() = selection == ToolSelection.ERASER

    fun styleOf(tool: InkTool): ToolStyle = styles.getValue(tool)

    /** Estilo con el que se dibuja con la herramienta de tinta. */
    val currentStrokeStyle: StrokeStyle
        get() = styleOf(currentTool).let { StrokeStyle(currentTool, it.color, it.width, nibAngleDeg) }

    /** Color y grosor de lo que está elegido (para la muestra de la barra y los favoritos). */
    val activeStyle: ToolStyle
        get() = when (selection) {
            ToolSelection.LINE -> line
            ToolSelection.TAPE -> tape
            ToolSelection.STICKY -> sticky
            else -> styleOf(currentTool)
        }

    fun withStyle(tool: InkTool, style: ToolStyle) = copy(styles = styles + (tool to style))

    /** Clave de favoritos de lo que está elegido. */
    val activeKey: String
        get() = when (selection) {
            ToolSelection.LINE -> "line"
            ToolSelection.TAPE -> "tape"
            ToolSelection.STICKY -> "sticky"
            else -> currentTool.name
        }

    fun favoritesFor(key: String): List<Int> = favoritesByKey[key] ?: defaultFavoritesFor(key)

    /** Los 5 favoritos de la herramienta elegida. */
    val favorites: List<Int> get() = favoritesFor(activeKey)

    /** Marca la casilla [slot] de la herramienta elegida como la usada más recientemente. */
    fun touchFavorite(slot: Int): ToolState {
        val list = listOf(slot) + (favoriteRecency[activeKey] ?: emptyList()).filter { it != slot }
        return copy(favoriteRecency = favoriteRecency + (activeKey to list))
    }

    /** Casilla de favoritos usada hace más tiempo (las nunca usadas primero, desde la última). */
    val leastRecentFavoriteSlot: Int
        get() {
            val used = favoriteRecency[activeKey] ?: emptyList()
            val never = (ToolDefaults.FAVORITE_SLOTS - 1 downTo 0).firstOrNull { it !in used }
            return never ?: used.last()
        }

    /** Opacidad (0..1) de la herramienta de tinta actual; el destacador tiene la suya fija. */
    val opacity: Float get() = android.graphics.Color.alpha(styleOf(currentTool).color) / 255f

    private fun defaultFavoritesFor(key: String): List<Int> = when (key) {
        InkTool.HIGHLIGHTER.name -> ToolDefaults.palette(InkTool.HIGHLIGHTER).take(ToolDefaults.FAVORITE_SLOTS)
        "line" -> ToolDefaults.linePalette.take(ToolDefaults.FAVORITE_SLOTS)
        "tape" -> ToolDefaults.tapePalette.take(ToolDefaults.FAVORITE_SLOTS)
        "sticky" -> listOf(3, 0, 5, 4, 7).map { ToolDefaults.pastelPalette[it] }
        else -> baseFavorites
    }.let { list -> if (list.size >= ToolDefaults.FAVORITE_SLOTS) list else (list + baseFavorites).take(ToolDefaults.FAVORITE_SLOTS) }
}

/**
 * Guarda la configuración de herramientas en SharedPreferences (almacenamiento clave-valor que
 * viene con Android), para que cada herramienta recuerde su color y grosor al cerrar la app.
 */
class ToolPreferences(context: Context) {

    private val prefs = context.getSharedPreferences("herramientas", Context.MODE_PRIVATE)

    /**
     * Cambio único a los favoritos pastel: cada casilla que todavía tiene el color por defecto
     * de antes pasa al nuevo; las que se fijaron a mano se respetan.
     */
    private fun toPastelFavorites(list: List<Int>): List<Int> = list.mapIndexed { i, col ->
        if (col == ToolDefaults.oldDefaultFavorites[i]) ToolDefaults.defaultFavorites[i] else col
    }

    private val INK_KEYS = setOf(InkTool.BALLPOINT.name, InkTool.FOUNTAIN.name, InkTool.PENCIL.name)

    private inline fun <reified E : Enum<E>> enumPref(key: String, default: E): E =
        prefs.getString(key, null)?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default

    fun load(): ToolState {
        val styles = InkTool.entries.associateWith { tool ->
            ToolStyle(
                color = prefs.getInt("${tool.name}.color", ToolDefaults.defaultColor(tool)),
                width = prefs.getFloat("${tool.name}.width", ToolDefaults.defaultWidth(tool))
                    .coerceIn(ToolDefaults.widthRange(tool)),
            )
        }
        val pastelUpgrade = !prefs.getBoolean("favPasteles", false)
        val favorites = prefs.getString("favorites", null)
            ?.split(',')
            ?.mapNotNull { it.toLongOrNull()?.toInt() }
            ?.takeIf { it.size == ToolDefaults.FAVORITE_SLOTS }
            ?.let { if (pastelUpgrade) toPastelFavorites(it) else it }
            ?: ToolDefaults.defaultFavorites
        // Compatibilidad con la Fase 3, que guardaba solo "eraserSelected".
        val legacyEraser = prefs.getBoolean("eraserSelected", false)
        val state = ToolState(
            selection = enumPref("selection", if (legacyEraser) ToolSelection.ERASER else ToolSelection.INK),
            currentTool = enumPref("currentTool", InkTool.BALLPOINT),
            styles = styles,
            baseFavorites = favorites,
            favoriteRecency = (InkTool.entries.map { it.name } + listOf("line", "tape", "sticky")).mapNotNull { key ->
                prefs.getString("favRecency.$key", null)?.split(',')?.mapNotNull { it.toIntOrNull() }
                    ?.filter { it in 0 until ToolDefaults.FAVORITE_SLOTS }?.takeIf { it.isNotEmpty() }?.let { key to it }
            }.toMap(),
            favoritesByKey = (InkTool.entries.map { it.name } + listOf("line", "tape", "sticky")).mapNotNull { key ->
                prefs.getString("favorites.$key", null)?.split(',')?.mapNotNull { it.toLongOrNull()?.toInt() }
                    ?.takeIf { it.size == ToolDefaults.FAVORITE_SLOTS }
                    ?.let { if (pastelUpgrade && key in INK_KEYS) toPastelFavorites(it) else it }
                    ?.let { key to it }
            }.toMap(),
            nibAngleDeg = prefs.getFloat("nibAngle", ToolDefaults.DEFAULT_NIB_ANGLE),
            smoothing = prefs.getInt("smoothing", 0),
            allowFingerDrawing = prefs.getBoolean("allowFinger", false),
            eraserMode = enumPref("eraserMode", EraserMode.CIRCLE),
            eraserSizeDp = prefs.getFloat("eraserSize", ToolDefaults.DEFAULT_ERASER_SIZE)
                .coerceIn(ToolDefaults.eraserSizeRange),
            line = ToolStyle(
                color = prefs.getInt("line.color", ToolDefaults.linePalette[0]),
                width = prefs.getFloat("line.width", ToolDefaults.DEFAULT_LINE_WIDTH).coerceIn(ToolDefaults.lineWidthRange),
            ),
            lineStyle = enumPref("line.style", LineStyle.SOLID),
            shapesEnabled = prefs.getBoolean("shapesEnabled", true),
            textFont = FontCatalog.byKey(prefs.getString("textFont", null) ?: FontCatalog.DEFAULT_KEY).key,
            beautifyByTool = InkTool.entries.associateWith { prefs.getBoolean("beautify.${it.name}", false) },
            beautifyFontByTool = InkTool.entries.mapNotNull { t ->
                prefs.getString("beautifyFont.${t.name}", null)?.let { t to FontCatalog.byKey(it).key }
            }.toMap(),
            tape = ToolStyle(
                color = prefs.getInt("tape.color", ToolDefaults.tapePalette[0]),
                width = prefs.getFloat("tape.width", ToolDefaults.DEFAULT_TAPE_WIDTH).coerceIn(ToolDefaults.tapeWidthRange),
            ),
            shapeFill = prefs.getBoolean("shapeFill", false),
            shapeFillAlpha = prefs.getFloat("shapeFillAlpha", ToolDefaults.DEFAULT_FILL_ALPHA).coerceIn(0.05f, 1f),
            sticky = ToolStyle(
                color = prefs.getInt("sticky.color", ToolDefaults.pastelPalette[3]),
                width = prefs.getFloat("sticky.size", ToolDefaults.DEFAULT_STICKY_SIZE).coerceIn(ToolDefaults.stickySizeRange),
            ),
            stickyShape = enumPref("sticky.shape", StickyShape.SQUARE),
            lowLatency = prefs.getBoolean("lowLatency", true),
            hoverBlocksFingers = prefs.getBoolean("hoverBlocksFingers", true),
        )
        if (pastelUpgrade) {
            save(state) // guarda los favoritos ya cambiados
            prefs.edit().putBoolean("favPasteles", true).apply()
        }
        return state
    }

    fun save(state: ToolState) {
        prefs.edit().apply {
            putString("selection", state.selection.name)
            putString("currentTool", state.currentTool.name)
            for ((tool, style) in state.styles) {
                putInt("${tool.name}.color", style.color)
                putFloat("${tool.name}.width", style.width)
            }
            // Los colores se guardan como Long sin signo para que el texto sea legible.
            putString("favorites", state.baseFavorites.joinToString(",") { (it.toLong() and 0xFFFFFFFFL).toString() })
            for ((key, list) in state.favoriteRecency) putString("favRecency.$key", list.joinToString(","))
            for ((key, list) in state.favoritesByKey) {
                putString("favorites.$key", list.joinToString(",") { (it.toLong() and 0xFFFFFFFFL).toString() })
            }
            putFloat("nibAngle", state.nibAngleDeg)
            putInt("smoothing", state.smoothing)
            putBoolean("allowFinger", state.allowFingerDrawing)
            remove("eraserSelected")
            putString("eraserMode", state.eraserMode.name)
            putFloat("eraserSize", state.eraserSizeDp)
            putInt("line.color", state.line.color)
            putFloat("line.width", state.line.width)
            putString("line.style", state.lineStyle.name)
            putBoolean("shapesEnabled", state.shapesEnabled)
            putString("textFont", state.textFont)
            for ((tool, on) in state.beautifyByTool) putBoolean("beautify.${tool.name}", on)
            for ((tool, font) in state.beautifyFontByTool) putString("beautifyFont.${tool.name}", font)
            putBoolean("hoverBlocksFingers", state.hoverBlocksFingers)
            putInt("tape.color", state.tape.color)
            putFloat("tape.width", state.tape.width)
            putBoolean("shapeFill", state.shapeFill)
            putFloat("shapeFillAlpha", state.shapeFillAlpha)
            putInt("sticky.color", state.sticky.color)
            putFloat("sticky.size", state.sticky.width)
            putString("sticky.shape", state.stickyShape.name)
            putBoolean("lowLatency", state.lowLatency)
        }.apply() // apply() escribe en segundo plano, sin bloquear la UI
    }
}
