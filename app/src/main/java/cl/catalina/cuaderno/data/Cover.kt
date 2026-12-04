package cl.catalina.cuaderno.data

/** Patrones de portada dibujados con código (sin imágenes). */
enum class CoverPattern(val label: String) {
    NONE("Liso"),
    STRIPES("Rayas"),
    DOTS("Puntos"),
    GRID("Cuadros"),
    WAVES("Ondas"),
    // Diseños de la biblioteca de Stitch (docs/referencias/biblioteca.html).
    LABEL("Etiqueta"),
    LINEN("Lino con faja"),
    LINE("Línea fina"),
    STAR("Sticker de estrella"),
    ;

    /** Patrones "clásicos" (rayas, puntos…): se ofrecen aparte, con cualquier color. */
    val classic: Boolean get() = ordinal <= WAVES.ordinal
}

/**
 * Portada de un cuaderno: un color con un patrón, o una imagen propia copiada a files/covers/.
 */
data class Cover(
    val color: Int,
    val pattern: CoverPattern = CoverPattern.NONE,
    /** Nombre del archivo de imagen; si no es null, la portada es esa imagen. */
    val imageFile: String? = null,
) {
    val isImage: Boolean get() = imageFile != null

    companion object {
        val presetColors: List<Int> = listOf(
            0xFF283593, // azul índigo
            0xFF00796B, // verde azulado
            0xFF2E7D32, // verde bosque
            0xFFF9A825, // mostaza
            0xFFD84315, // terracota
            0xFF8E2443, // burdeo
            0xFF7E57C2, // lila
            0xFF546E7A, // pizarra
            0xFFB08D57, // kraft
            0xFF263238, // casi negro
        ).map { it.toInt() }

        /**
         * Portadas prediseñadas del diseño: morado con etiqueta, salvia de lino con faja,
         * terracota con línea fina, azul marino con estrella y 4 colores lisos.
         * Todas se dibujan con un degradado a 145° (ver NotebookCover).
         */
        val designs: List<Cover> = listOf(
            Cover(0xFF4C3575.toInt(), CoverPattern.LABEL),
            Cover(0xFF52796F.toInt(), CoverPattern.LINEN),
            Cover(0xFFC0563E.toInt(), CoverPattern.LINE),
            Cover(0xFF1E293B.toInt(), CoverPattern.STAR),
            Cover(0xFF2D4E86.toInt()), // azul tinta
            Cover(0xFF7B2D3A.toInt()), // burdeo
            Cover(0xFFB8862F.toInt()), // mostaza
            Cover(0xFF3B3D44.toInt()), // grafito
        )

        val default = designs[0]
    }
}
