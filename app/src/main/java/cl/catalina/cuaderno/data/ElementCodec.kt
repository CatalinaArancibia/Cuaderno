package cl.catalina.cuaderno.data

import cl.catalina.cuaderno.ink.model.InkTool
import cl.catalina.cuaderno.ink.model.Stroke
import cl.catalina.cuaderno.ink.model.StrokePoint
import cl.catalina.cuaderno.ink.model.StrokeStyle
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Convierte elementos de página a bytes para guardarlos en Room (columna BLOB) y viceversa.
 *
 * Se usa un formato binario propio en vez de JSON porque una página puede tener miles de
 * trazos con cientos de puntos: en binario cada punto ocupa 24 bytes y se lee muy rápido.
 * El primer byte es la versión del formato, para poder cambiarlo en el futuro sin perder datos.
 */
object ElementCodec {

    const val TYPE_STROKE = "stroke"

    private const val STROKE_VERSION: Byte = 1
    private const val HEADER_BYTES = 1 + 1 + 4 + 4 + 4 + 4
    private const val POINT_BYTES = 6 * 4

    fun encodeStroke(s: Stroke): ByteArray {
        val buf = ByteBuffer.allocate(HEADER_BYTES + s.points.size * POINT_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(STROKE_VERSION)
        buf.put(s.style.tool.ordinal.toByte())
        buf.putInt(s.style.color)
        buf.putFloat(s.style.width)
        buf.putFloat(s.style.nibAngleDeg)
        buf.putInt(s.points.size)
        for (p in s.points) {
            buf.putFloat(p.x)
            buf.putFloat(p.y)
            buf.putFloat(p.pressure)
            buf.putInt(p.timeMs.coerceIn(0, Int.MAX_VALUE.toLong()).toInt())
            buf.putFloat(p.tilt)
            buf.putFloat(p.orientation)
        }
        return buf.array()
    }

    fun decodeStroke(id: Long, data: ByteArray): Stroke {
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val version = buf.get()
        require(version == STROKE_VERSION) { "Versión de trazo desconocida: $version" }
        val tool = InkTool.entries.getOrElse(buf.get().toInt()) { InkTool.BALLPOINT }
        val color = buf.getInt()
        val width = buf.getFloat()
        val nib = buf.getFloat()
        val n = buf.getInt()
        val points = ArrayList<StrokePoint>(n)
        repeat(n) {
            points += StrokePoint(
                x = buf.getFloat(),
                y = buf.getFloat(),
                pressure = buf.getFloat(),
                timeMs = buf.getInt().toLong(),
                tilt = buf.getFloat(),
                orientation = buf.getFloat(),
            )
        }
        return Stroke(StrokeStyle(tool, color, width, nib), points, id)
    }
}
