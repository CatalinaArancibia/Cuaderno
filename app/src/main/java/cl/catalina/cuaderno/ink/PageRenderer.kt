package cl.catalina.cuaderno.ink

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import cl.catalina.cuaderno.data.db.NotebookEntity
import cl.catalina.cuaderno.data.db.PageEntity
import cl.catalina.cuaderno.ink.model.ImageElement
import cl.catalina.cuaderno.ink.model.PageElement
import kotlin.math.ceil

/**
 * Dibuja una página completa FUERA de la pantalla: miniaturas, exportar a PNG/PDF, plantillas y
 * stickers. Usa los mismos dibujantes que el lienzo, así se ve igual que en el editor.
 * Se llama desde hilos de fondo (lee imágenes del disco si hace falta).
 */
object PageRenderer {

    /** La hoja de una página: la suya propia o la del cuaderno por defecto. */
    fun paperOf(page: PageEntity, nb: NotebookEntity) = PaperSpec(
        PaperType.from(page.paperType ?: nb.paperType),
        PaperColor.from(page.paperColor ?: nb.paperColor),
        page.agendaDate?.let { java.time.LocalDate.ofEpochDay(it) },
        page.agendaAccent,
    )

    /**
     * Dibuja sobre [canvas], que ya debe estar en coordenadas de página (puntos).
     * [pdfBackground] = la página del PDF de fondo ya renderizada (cubre toda la hoja), o null.
     * [drawPaper] = false para no dibujar el fondo (stickers con fondo transparente).
     */
    fun draw(
        canvas: Canvas,
        width: Float,
        height: Float,
        paper: PaperSpec,
        pdfBackground: Bitmap?,
        elements: List<PageElement>,
        drawPaper: Boolean = true,
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = RectF(0f, 0f, width, height)
        if (drawPaper) {
            if (pdfBackground != null) {
                paint.color = Color.WHITE
                canvas.drawRect(rect, paint)
                canvas.drawBitmap(pdfBackground, null, rect, Paint(Paint.FILTER_BITMAP_FLAG))
            } else {
                paint.color = paper.color.argb
                canvas.drawRect(rect, paint)
                PaperRenderer.drawPattern(canvas, paper, paint, width, height)
            }
        }
        canvas.save()
        canvas.clipRect(rect)
        drawElements(canvas, elements, paint)
        canvas.restore()
    }

    /** Elementos en su orden de capas: destacador e imágenes, luego la tinta, y encima la cinta. */
    fun drawElements(canvas: Canvas, elements: List<PageElement>, paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)) {
        for (e in elements) if (e is ImageElement) ImageCache.loadSync(e.file)
        for (layer in 0..2) {
            for (e in elements) if (ElementRenderer.layerOf(e) == layer) ElementRenderer.draw(canvas, e, paint)
        }
    }

    /** La página como bitmap de [widthPx] píxeles de ancho. */
    fun renderBitmap(
        width: Float,
        height: Float,
        widthPx: Int,
        paper: PaperSpec,
        pdfBackground: Bitmap?,
        elements: List<PageElement>,
    ): Bitmap {
        val scale = widthPx / width
        val bmp = Bitmap.createBitmap(widthPx, ceil(height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(scale, scale)
        draw(c, width, height, paper, pdfBackground, elements)
        return bmp
    }
}
