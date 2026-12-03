package cl.catalina.cuaderno.data

/** Patrones de portada dibujados con código (sin imágenes). */
enum class CoverPattern(val label: String) {
    NONE("Liso"),
    STRIPES("Rayas"),
    DOTS("Puntos"),
    GRID("Cuadros"),
    WAVES("Ondas"),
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

        val default = Cover(presetColors[0], CoverPattern.NONE)
    }
}
