package cl.catalina.cuaderno.data

import cl.catalina.cuaderno.ink.model.StickyShape
import cl.catalina.cuaderno.ink.model.StickyNoteElement
import cl.catalina.cuaderno.ink.model.ImageElement
import cl.catalina.cuaderno.ink.model.InkTool
import cl.catalina.cuaderno.ink.model.LineStyle
import cl.catalina.cuaderno.ink.model.PageElement
import cl.catalina.cuaderno.ink.model.ShapeElement
import cl.catalina.cuaderno.ink.model.ShapeKind
import cl.catalina.cuaderno.ink.model.Stroke
import cl.catalina.cuaderno.ink.model.StrokePoint
import cl.catalina.cuaderno.ink.model.StrokeStyle
import cl.catalina.cuaderno.ink.model.TextElement
import cl.catalina.cuaderno.ink.model.TapeElement
import cl.catalina.cuaderno.ink.model.LinkElement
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
    const val TYPE_IMAGE = "image"
    const val TYPE_TAPE = "tape"
    const val TYPE_LINK = "link"
    const val TYPE_STICKY = "sticky"

    private const val SHAPE_VERSION: Byte = 1

    fun typeOf(e: PageElement): String = when (e) {
        is Stroke -> TYPE_STROKE
        is ShapeElement -> TYPE_SHAPE
        is TextElement -> TYPE_TEXT
        is ImageElement -> TYPE_IMAGE
        is TapeElement -> TYPE_TAPE
        is LinkElement -> TYPE_LINK
        is StickyNoteElement -> TYPE_STICKY
    }

    fun encode(e: PageElement): ByteArray = when (e) {
        is Stroke -> encodeStroke(e)
        is ShapeElement -> encodeShape(e)
        is TextElement -> encodeText(e)
        is ImageElement -> encodeImage(e)
        is TapeElement -> encodeTape(e)
        is LinkElement -> encodeLink(e)
        is StickyNoteElement -> encodeSticky(e)
    }

    /** null si el tipo es desconocido (p. ej., datos de una versión futura de la app). */
    fun decode(id: Long, type: String, data: ByteArray): PageElement? = when (type) {
        TYPE_STROKE -> decodeStroke(id, data)
        TYPE_SHAPE -> decodeShape(id, data)
        TYPE_TEXT -> decodeText(id, data)
        TYPE_IMAGE -> decodeImage(id, data)
        TYPE_TAPE -> decodeTape(id, data)
        TYPE_LINK -> decodeLink(id, data)
        TYPE_STICKY -> decodeSticky(id, data)
        else -> null
    }

    private const val LINK_VERSION: Byte = 1

    fun encodeLink(l: LinkElement): ByteArray {
        val url = (l.url ?: "").toByteArray(Charsets.UTF_8)
        val buf = ByteBuffer.allocate(1 + 4 * 4 + 8 + 4 + url.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(LINK_VERSION)
        buf.putFloat(l.x).putFloat(l.y).putFloat(l.width).putFloat(l.height)
        buf.putLong(l.targetPageId ?: -1L)
        buf.putInt(url.size).put(url)
        return buf.array()
    }

    fun decodeLink(id: Long, data: ByteArray): LinkElement {
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val version = buf.get()
        require(version == LINK_VERSION) { "Versión de enlace desconocida: $version" }
        val x = buf.getFloat(); val y = buf.getFloat(); val w = buf.getFloat(); val h = buf.getFloat()
        val page = buf.getLong().takeIf { it >= 0 }
        val url = ByteArray(buf.getInt()).also { buf.get(it) }.toString(Charsets.UTF_8).ifEmpty { null }
        return LinkElement(x, y, w, h, page, url, id)
    }

    private const val STICKY_VERSION: Byte = 1

    fun encodeSticky(n: StickyNoteElement): ByteArray {
        val buf = ByteBuffer.allocate(1 + 1 + 5 * 4 + 4).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(STICKY_VERSION)
        buf.put(n.shape.ordinal.toByte())
        buf.putFloat(n.x).putFloat(n.y).putFloat(n.width).putFloat(n.height).putFloat(n.rotation)
        buf.putInt(n.color)
        return buf.array()
    }

    fun decodeSticky(id: Long, data: ByteArray): StickyNoteElement {
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val version = buf.get()
        require(version == STICKY_VERSION) { "Versión de post-it desconocida: $version" }
        val shape = StickyShape.entries.getOrElse(buf.get().toInt()) { StickyShape.SQUARE }
        return StickyNoteElement(
            shape = shape, x = buf.getFloat(), y = buf.getFloat(), width = buf.getFloat(),
            height = buf.getFloat(), rotation = buf.getFloat(), color = buf.getInt(), id = id,
        )
    }

    private const val TAPE_VERSION: Byte = 1

    fun encodeTape(t: TapeElement): ByteArray {
        val buf = ByteBuffer.allocate(1 + 5 * 4 + 4 + 1).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(TAPE_VERSION)
        buf.putFloat(t.x1).putFloat(t.y1).putFloat(t.x2).putFloat(t.y2).putFloat(t.width)
        buf.putInt(t.color)
        buf.put(if (t.hidden) 1 else 0)
        return buf.array()
    }

    fun decodeTape(id: Long, data: ByteArray): TapeElement {
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val version = buf.get()
        require(version == TAPE_VERSION) { "Versión de cinta desconocida: $version" }
        return TapeElement(
            x1 = buf.getFloat(), y1 = buf.getFloat(), x2 = buf.getFloat(), y2 = buf.getFloat(),
            width = buf.getFloat(), color = buf.getInt(), hidden = buf.get().toInt() != 0, id = id,
        )
    }

    private const val IMAGE_VERSION: Byte = 1

    fun encodeImage(e: ImageElement): ByteArray {
        val file = e.file.toByteArray(Charsets.UTF_8)
        val buf = ByteBuffer.allocate(1 + 4 + file.size + 5 * 4).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(IMAGE_VERSION)
        buf.putInt(file.size).put(file)
        buf.putFloat(e.x)
        buf.putFloat(e.y)
        buf.putFloat(e.width)
        buf.putFloat(e.height)
        buf.putFloat(e.rotation)
        return buf.array()
    }

    fun decodeImage(id: Long, data: ByteArray): ImageElement {
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val version = buf.get()
        require(version == IMAGE_VERSION) { "Versión de imagen desconocida: $version" }
        val file = ByteArray(buf.getInt()).also { buf.get(it) }.toString(Charsets.UTF_8)
        return ImageElement(
            file = file, x = buf.getFloat(), y = buf.getFloat(),
            width = buf.getFloat(), height = buf.getFloat(), rotation = buf.getFloat(), id = id,
        )
    }

    /** Solo el nombre del archivo de una imagen guardada (para limpiar archivos sin usar). */
    fun imageFileOf(data: ByteArray): String? = runCatching { decodeImage(0, data).file }.getOrNull()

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
