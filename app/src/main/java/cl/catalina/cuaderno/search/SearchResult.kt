package cl.catalina.cuaderno.search

/** Un resultado de la búsqueda global, listo para mostrar. */
data class SearchResult(
    val pageId: Long,
    val notebookId: Long,
    val notebookName: String,
    /** Número de página (desde 1). */
    val pageNumber: Int,
    /** El renglón donde aparece la búsqueda. */
    val snippet: String,
)
