package cl.catalina.cuaderno.data

import cl.catalina.cuaderno.ink.model.PageElement
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/**
 * Guarda una lista de elementos en un archivo (stickers y plantillas, Fase 17), con el mismo
 * formato binario que usa la base de datos (ElementCodec). Formato: "CPK1", cantidad y, por cada
 * elemento, su tipo y sus bytes.
 */
object ElementPack {
    private const val MAGIC = 0x43504B31 // "CPK1"

    fun write(file: File, elements: List<PageElement>) {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(MAGIC)
            out.writeInt(elements.size)
            for (e in elements) {
                val data = ElementCodec.encode(e)
                out.writeUTF(ElementCodec.typeOf(e))
                out.writeInt(data.size)
                out.write(data)
            }
        }
        file.parentFile?.mkdirs()
        file.writeBytes(bytes.toByteArray())
    }

    /** Lee los elementos con ids NUEVOS (cada inserción crea elementos distintos). */
    fun read(file: File): List<PageElement> {
        DataInputStream(file.inputStream().buffered()).use { input ->
            require(input.readInt() == MAGIC) { "Archivo de elementos desconocido" }
            val n = input.readInt()
            val out = ArrayList<PageElement>(n)
            repeat(n) {
                val type = input.readUTF()
                val data = ByteArray(input.readInt()).also { input.readFully(it) }
                runCatching { ElementCodec.decode(Ids.next(), type, data) }.getOrNull()?.let(out::add)
            }
            return out
        }
    }
}
