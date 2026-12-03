package cl.catalina.cuaderno.ink

/**
 * Tamaño de la página en "unidades de página". Usamos puntos tipográficos (1/72 de pulgada),
 * igual que PDF: una hoja A4 vertical mide 595 × 842 pt. Todos los trazos se guardan en estas
 * unidades, lo que simplifica después exportar a PDF y poner PDFs importados de fondo.
 */
object PageGeometry {
    const val WIDTH = 595f
    const val HEIGHT = 842f
}
