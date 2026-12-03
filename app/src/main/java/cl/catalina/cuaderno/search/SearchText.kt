package cl.catalina.cuaderno.search

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.Normalizer

/** Un renglón indexado: su texto y su rectángulo en la página (coordenadas de página). */
data class IndexRegion(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float)

/** Utilidades de texto para la búsqueda (Kotlin puro, con pruebas). */
object SearchText {

    private val diacritics = Regex("\\p{Mn}+")
    private val nonWord = Regex("[^\\p{L}\\p{N}]+")

    /** Minúsculas, sin tildes ni signos: "¡Camión, Ñandú!" → "camion nandu". */
    fun normalize(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
            .replace(diacritics, "")
            .replace(nonWord, " ")
            .trim()

    fun terms(query: String): List<String> = normalize(query).split(' ').filter { it.isNotEmpty() }

    /**
     * Consulta para FTS4: cada palabra como prefijo y todas obligatorias ("camio arbo" →
     * "camio* arbo*"). Tras normalizar solo quedan letras y números, así que no hay que escapar nada.
     */
    fun ftsQuery(query: String): String? = terms(query).takeIf { it.isNotEmpty() }?.joinToString(" ") { "$it*" }

    /** ¿El renglón contiene alguna palabra que empiece con alguno de los términos? */
    fun regionMatches(region: IndexRegion, terms: List<String>): Boolean {
        val words = normalize(region.text).split(' ')
        return terms.any { t -> words.any { it.startsWith(t) } }
    }

    // ---- formato binario de los renglones (columna regions de page_index)

    private const val VERSION: Byte = 1

    fun encodeRegions(regions: List<IndexRegion>): ByteArray {
        val texts = regions.map { it.text.toByteArray(Charsets.UTF_8) }
        val buf = ByteBuffer.allocate(1 + 4 + texts.sumOf { 4 + it.size + 16 }).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(VERSION)
        buf.putInt(regions.size)
        for ((r, t) in regions.zip(texts)) {
            buf.putInt(t.size).put(t)
            buf.putFloat(r.left).putFloat(r.top).putFloat(r.right).putFloat(r.bottom)
        }
        return buf.array()
    }

    fun decodeRegions(data: ByteArray): List<IndexRegion> {
        if (data.isEmpty()) return emptyList()
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        if (buf.get() != VERSION) return emptyList()
        return List(buf.getInt()) {
            val text = ByteArray(buf.getInt()).also { buf.get(it) }.toString(Charsets.UTF_8)
            IndexRegion(text, buf.getFloat(), buf.getFloat(), buf.getFloat(), buf.getFloat())
        }
    }
}
