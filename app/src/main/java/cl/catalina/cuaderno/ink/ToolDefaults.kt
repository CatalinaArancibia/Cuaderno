package cl.catalina.cuaderno.ink

import cl.catalina.cuaderno.ink.model.InkTool

/** Modos del borrador: círculo (borra lo que toca) o lazo (borra lo que encierra). */
enum class EraserMode { CIRCLE, LASSO }

/**
 * Qué está elegido en la barra. TEXT = tocar la página para escribir un texto con el teclado;
 * TAPE = cinta adhesiva para estudiar; LASER = puntero láser (no se guarda).
 */
enum class ToolSelection { INK, LINE, ERASER, SELECT, TEXT, TAPE, LASER, STICKY }

/** Valores por defecto, rangos y paletas de cada herramienta. */
object ToolDefaults {

    private val inkPalette = listOf(
        0xFF1B1B1F, // negro
        0xFF5F6368, // gris
        0xFF1A237E, // azul marino
        0xFF1E88E5, // azul
        0xFF00ACC1, // turquesa
        0xFF2E7D32, // verde
        0xFFF9A825, // mostaza
        0xFFEF6C00, // naranjo
        0xFFD32F2F, // rojo
        0xFF7B1FA2, // morado
    ).map { it.toInt() }

    private val pencilPalette = listOf(
        0xFF2B2B2B, // grafito oscuro
        0xFF555555, // grafito
        0xFF8A8A8A, // grafito claro
        0xFF3949AB,
        0xFF00897B,
        0xFF43A047,
        0xFFFDD835,
        0xFFFB8C00,
        0xFFE53935,
        0xFF8E24AA,
    ).map { it.toInt() }

    private val highlighterPalette = listOf(
        0xFFFFEB3B, // amarillo
        0xFF76FF03, // verde
        0xFF40C4FF, // celeste
        0xFFFF4081, // rosado
        0xFFFFAB40, // naranjo
        0xFFB388FF, // lila
        0xFFFF5252, // rojo
        0xFF448AFF, // azul
        0xFF64FFDA, // menta
        0xFFBDBDBD, // gris
    ).map { it.toInt() }

    fun palette(tool: InkTool): List<Int> = when (tool) {
        InkTool.BALLPOINT, InkTool.FOUNTAIN -> inkPalette
        InkTool.PENCIL -> pencilPalette
        InkTool.HIGHLIGHTER -> highlighterPalette
    }

    /** Rango del slider de grosor, en puntos de página. */
    fun widthRange(tool: InkTool): ClosedFloatingPointRange<Float> = when (tool) {
        InkTool.BALLPOINT -> 0.4f..6f
        InkTool.FOUNTAIN -> 1f..12f
        InkTool.PENCIL -> 0.5f..8f
        InkTool.HIGHLIGHTER -> 4f..30f
    }

    fun defaultColor(tool: InkTool): Int = when (tool) {
        InkTool.BALLPOINT -> inkPalette[0]
        InkTool.FOUNTAIN -> inkPalette[2]
        InkTool.PENCIL -> pencilPalette[0]
        InkTool.HIGHLIGHTER -> highlighterPalette[0]
    }

    fun defaultWidth(tool: InkTool): Float = when (tool) {
        InkTool.BALLPOINT -> 1.4f
        InkTool.FOUNTAIN -> 3f
        InkTool.PENCIL -> 1.6f
        InkTool.HIGHLIGHTER -> 14f
    }

    fun displayName(tool: InkTool): String = when (tool) {
        InkTool.BALLPOINT -> "Bolígrafo"
        InkTool.FOUNTAIN -> "Pluma"
        InkTool.PENCIL -> "Lápiz"
        InkTool.HIGHLIGHTER -> "Destacador"
    }

    const val DEFAULT_NIB_ANGLE = 40f
    const val FAVORITE_SLOTS = 5
    /** Favoritos de la repisa para las herramientas de tinta: negro y pasteles (celeste, rosado, verde, morado). */
    val defaultFavorites: List<Int> get() =
        listOf(inkPalette[0], pastelPalette[5], pastelPalette[0], pastelPalette[4], pastelPalette[7])

    /** Favoritos por defecto de antes (negro, azul, rojo, verde, amarillo), para cambiarlos una vez. */
    val oldDefaultFavorites: List<Int> get() =
        listOf(inkPalette[0], inkPalette[3], inkPalette[8], inkPalette[5], highlighterPalette[0])

    /** Opacidad con la que se dibuja el destacador. */
    const val HIGHLIGHTER_ALPHA = 0.38f

    /** Diámetro del círculo del borrador en pantalla (dp). */
    val eraserSizeRange = 10f..90f
    const val DEFAULT_ERASER_SIZE = 28f

    /** Línea divisoria. */
    val lineWidthRange = 0.5f..8f
    const val DEFAULT_LINE_WIDTH = 1.2f
    val linePalette: List<Int> get() = inkPalette

    /** Cinta adhesiva: colores pastel opacos y alto de la tira (pt). */
    val tapePalette = listOf(
        0xFF8FB8DE, 0xFFF4A6A6, 0xFFF6D186, 0xFFA8D5A2, 0xFFC3AED6, 0xFFF7B788, 0xFF9AD0D3, 0xFFB0B0B0,
    ).map { it.toInt() }
    val tapeWidthRange = 8f..48f
    const val DEFAULT_TAPE_WIDTH = 18f

    /**
     * Pasteles (primarios y secundarios en tono suave): rosado, rojo, naranja, amarillo, verde,
     * celeste, azul y morado. Aparecen en todas las selecciones de color.
     */
    val pastelPalette = listOf(
        0xFFF6B3CB, // rosado
        0xFFF4A9A3, // rojo pastel
        0xFFF9C59A, // naranja
        0xFFF8E39A, // amarillo
        0xFFB7E1A9, // verde
        0xFFA6DAF2, // celeste
        0xFFA9BFF0, // azul pastel
        0xFFCDB5EA, // morado
    ).map { it.toInt() }

    /** Post-it: ancho (pt) con que se crea. */
    val stickySizeRange = 40f..240f
    const val DEFAULT_STICKY_SIZE = 110f

    /** Opacidad por defecto del relleno de figuras. */
    const val DEFAULT_FILL_ALPHA = 0.3f

    /** Nivel máximo de suavizado en ajustes (0 = desactivado). */
    const val MAX_SMOOTHING = 10
}
