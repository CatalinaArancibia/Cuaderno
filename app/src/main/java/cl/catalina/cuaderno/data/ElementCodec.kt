package cl.catalina.cuaderno.data

import cl.catalina.cuaderno.ink.model.InkTool
import cl.catalina.cuaderno.ink.model.LineStyle
import cl.catalina.cuaderno.ink.model.PageElement
import cl.catalina.cuaderno.ink.model.ShapeElement
import cl.catalina.cuaderno.ink.model.ShapeKind
import cl.catalina.cuaderno.ink.model.Stroke
import cl.catalina.cuaderno.ink.model.StrokePoint
import cl.catalina.cuaderno.ink.model.StrokeStyle
import cl.catalina.cuaderno.ink.model.TextElement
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
    const val TYPE_SHAPE = "shape"
    const val TYPE_TEXT = "text"

    private const val SHAPE_VERSION: Byte = 1

    fun typeOf(e: PageElement): String = when (e) {
        is Stroke -> TYPE_STROKE
        is ShapeElement -> TYPE_SHAPE
        is TextElement -> TYPE_TEXT
    }

    fun encode(e: PageElement): ByteArray = when (e) {
        is Stroke -> encodeStroke(e)
        is ShapeElement -> encodeShape(e)
        is TextElement -> encodeText(e)
    }

    /** null si el tipo es desconocido (p. ej., datos de una versión futura de la app). */
    fun decode(id: Long, type: String, data: ByteArray): PageElement? = when (type) {
        TYPE_STROKE -> decodeStroke(id, data)
        TYPE_SHAPE -> decodeShape(id, data)
        TYPE_TEXT -> decodeText(id, data)
        else -> null
    }

    private const val TEXT_VERSION: Byte = 1

    fun encodeText(t: TextElement): ByteArray {
        val text = t.text.toByteArray(Charsets.UTF_8)
        val font = t.font.toByteArray(Charsets.UTF_8)
        val buf = ByteBuffer.allocate(1 + 4 + font.size + 4 + text.size + 5 * 4).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(TEXT_VERSION)
        buf.putInt(font.size).put(font)
        buf.putInt(text.size).put(text)
        buf.putFloat(t.size)
        buf.putInt(t.color)
        buf.putFloat(t.x)
        buf.putFloat(t.y)
        buf.putFloat(t.rotation)
        return buf.array()
    }

    fun decodeText(id: Long, data: ByteArray): TextElement {
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val version = buf.get()
        require(version == TEXT_VERSION) { "Versión de texto desconocida: $version" }
        val font = ByteArray(buf.getInt()).also { buf.get(it) }.toString(Charsets.UTF_8)
        val text = ByteArray(buf.getInt()).also { buf.get(it) }.toString(Charsets.UTF_8)
        return TextElement(
            text = text, font = font, size = buf.getFloat(), color = buf.getInt(),
            x = buf.getFloat(), y = buf.getFloat(), rotation = buf.getFloat(), id = id,
        )
    }

    fun encodeShape(s: ShapeElement): ByteArray {
        val buf = ByteBuffer.allocate(1 + 1 + 4 + 4 + 1 + 1 + 4 + 4 + s.geometry.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(SHAPE_VERSION)
        buf.put(s.kind.ordinal.toByte())
        buf.putInt(s.color)
        buf.putFloat(s.width)
        buf.put(s.lineStyle.ordinal.toByte())
        var flags = 0
        if (s.highlighter) flags = flags or 1
        if (s.fillColor != null) flags = flags or 2
        buf.put(flags.toByte())
        buf.putInt(s.fillColor ?: 0)
        buf.putInt(s.geometry.size)
        for (v in s.geometry) buf.putFloat(v)
        return buf.array()
    }

    fun decodeShape(id: Long, data: ByteArray): ShapeElement {
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val version = buf.get()
        require(version == SHAPE_VERSION) { "Versión de figura desconocida: $version" }
        val kind = ShapeKind.entries[buf.get().toInt()]
        val color = buf.getInt()
        val width = buf.getFloat()
        val style = LineStyle.entries.getOrElse(buf.get().toInt()) { LineStyle.SOLID }
        val flags = buf.get().toInt()
        val fill = buf.getInt()
        val geometry = FloatArray(buf.getInt()) { buf.getFloat() }
        return ShapeElement(
            kind, geometry, color, width, style,
            highlighter = flags and 1 != 0,
            fillColor = if (flags and 2 != 0) fill else null,
            id = id,
        )
    }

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
