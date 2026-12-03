package cl.catalina.cuaderno.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.net.Uri
import androidx.room.withTransaction
import cl.catalina.cuaderno.data.db.CuadernoDatabase
import cl.catalina.cuaderno.data.db.ElementEntity
import cl.catalina.cuaderno.data.db.StickerEntity
import cl.catalina.cuaderno.data.db.TemplateEntity
import cl.catalina.cuaderno.editor.Affine
import cl.catalina.cuaderno.editor.ElementTransform
import cl.catalina.cuaderno.ink.PageRenderer
import cl.catalina.cuaderno.ink.PaperSpec
import cl.catalina.cuaderno.ink.model.ImageElement
import cl.catalina.cuaderno.ink.model.LinkElement
import cl.catalina.cuaderno.ink.model.PageElement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Stickers y plantillas propias (Fase 17).
 *
 * - Un sticker son elementos (trazos, figuras, texto, imágenes) guardados en files/stickers/,
 *   movidos para que empiecen en (0, 0), con una miniatura PNG.
 * - Una plantilla es la hoja y los elementos de una página, en files/templates/.
 *
 * Las imágenes que contienen se copian a la carpeta del sticker/plantilla (así no las borra la
 * limpieza de imágenes sin uso) y, al insertarlas, de vuelta a files/images/ con un nombre nuevo.
 */
class StickerTemplateStore(
    private val context: Context,
    private val db: CuadernoDatabase,
    private val repo: NotebookRepository,
) {
    private val dao get() = db.extrasDao()
    private val stickersDir get() = File(context.filesDir, "stickers").apply { mkdirs() }
    private val templatesDir get() = File(context.filesDir, "templates").apply { mkdirs() }
    private val imagesDir get() = File(context.filesDir, "images").apply { mkdirs() }

    val stickers = dao.stickersFlow()
    val templates = dao.templatesFlow()

    fun stickerThumb(s: StickerEntity) = File(stickersDir, s.thumb)
    fun templateThumb(t: TemplateEntity) = File(templatesDir, t.thumb)

    // ------------------------------------------------------------------ stickers

    /** Guarda [elements] como sticker. */
    suspend fun saveSticker(name: String, elements: List<PageElement>) = withContext(Dispatchers.IO) {
        val usable = elements.filter { it !is LinkElement }
        if (usable.isEmpty()) return@withContext
        val b = boundsOf(usable)
        val moved = usable.map { ElementTransform.apply(it, Affine.translate(-b.left, -b.top)) }
        val packed = copyImagesInto(moved, stickersDir)
        val id = UUID.randomUUID().toString()
        ElementPack.write(File(stickersDir, "st_$id.cpk"), packed)
        writeThumb(File(stickersDir, "st_$id.png"), moved, b.width(), b.height(), 256)
        dao.insertSticker(StickerEntity(name = name.ifBlank { "Sticker" }, file = "st_$id.cpk", thumb = "st_$id.png", createdAt = System.currentTimeMillis()))
    }

    /** Crea un sticker a partir de una imagen PNG (con transparencia, si la tiene). */
    suspend fun importStickerImage(uri: Uri, name: String) {
        val img = repo.files.importImage(uri)
        val s = minOf(160f / img.bitmap.width, 160f / img.bitmap.height, 1f)
        val e = ImageElement(img.name, 0f, 0f, img.bitmap.width * s, img.bitmap.height * s)
        saveSticker(name, listOf(e))
    }

    /** Los elementos del sticker, listos para insertar (ids nuevos, imágenes restauradas). */
    suspend fun loadSticker(id: Long): List<PageElement> = withContext(Dispatchers.IO) {
        val s = dao.sticker(id) ?: return@withContext emptyList()
        restoreImages(ElementPack.read(File(stickersDir, s.file)), stickersDir)
    }

    suspend fun setStickerFavorite(id: Long, favorite: Boolean) = dao.setStickerFavorite(id, favorite)

    suspend fun deleteSticker(id: Long) = withContext(Dispatchers.IO) {
        val s = dao.sticker(id) ?: return@withContext
        deletePack(File(stickersDir, s.file), stickersDir)
        File(stickersDir, s.thumb).delete()
        dao.deleteSticker(id)
    }

    // ------------------------------------------------------------------ plantillas

    /**
     * Guarda la página como plantilla: su hoja y sus elementos (sin enlaces). El fondo de un PDF
     * importado NO se incluye (la plantilla queda con la hoja del cuaderno).
     */
    suspend fun saveTemplate(name: String, paper: PaperSpec, width: Float, height: Float, elements: List<PageElement>) =
        withContext(Dispatchers.IO) {
            val usable = elements.filter { it !is LinkElement }
            val packed = copyImagesInto(usable, templatesDir)
            val id = UUID.randomUUID().toString()
            ElementPack.write(File(templatesDir, "pl_$id.cpk"), packed)
            val thumb = File(templatesDir, "pl_$id.png")
            val bmp = PageRenderer.renderBitmap(width, height, 240, paper, null, usable)
            thumb.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
            dao.insertTemplate(
                TemplateEntity(
                    name = name.ifBlank { "Plantilla" }, paperType = paper.type.name, paperColor = paper.color.name,
                    width = width, height = height, file = "pl_$id.cpk", thumb = "pl_$id.png", createdAt = System.currentTimeMillis(),
                ),
            )
        }

    /** Crea una página nueva en [position] con la hoja y los elementos de la plantilla. Devuelve su id. */
    suspend fun addPageFromTemplate(notebookId: Long, position: Int, templateId: Long): Long? = withContext(Dispatchers.IO) {
        val t = dao.template(templateId) ?: return@withContext null
        val elements = restoreImages(ElementPack.read(File(templatesDir, t.file)), templatesDir)
        val pageId = repo.addPage(notebookId, position)
        db.withTransaction {
            db.pageDao().setPaper(pageId, t.paperType, t.paperColor)
            db.pageDao().setSize(pageId, t.width, t.height)
            val entities = elements.map { ElementEntity(it.id, pageId, ElementCodec.typeOf(it), ElementCodec.encode(it)) }
            entities.chunked(200).forEach { db.elementDao().upsert(it) }
        }
        pageId
    }

    suspend fun deleteTemplate(id: Long) = withContext(Dispatchers.IO) {
        val t = dao.template(id) ?: return@withContext
        deletePack(File(templatesDir, t.file), templatesDir)
        File(templatesDir, t.thumb).delete()
        dao.deleteTemplate(id)
    }

    // ------------------------------------------------------------------ utilidades

    private fun boundsOf(elements: List<PageElement>): RectF {
        val b = RectF(elements[0].bounds)
        for (e in elements) b.union(e.bounds)
        return b
    }

    /** Copia las imágenes a [dir] (con nombre nuevo) y devuelve los elementos que apuntan a esas copias. */
    private fun copyImagesInto(elements: List<PageElement>, dir: File): List<PageElement> = elements.map { e ->
        if (e !is ImageElement) return@map e
        val src = File(imagesDir, e.file)
        if (!src.exists()) return@map e
        val name = "img_${UUID.randomUUID()}.${src.extension}"
        src.copyTo(File(dir, name), overwrite = true)
        ImageElement(name, e.x, e.y, e.width, e.height, e.rotation, e.id)
    }

    /** Lo contrario: copia las imágenes de [dir] a files/images/ con nombre nuevo. */
    private fun restoreImages(elements: List<PageElement>, dir: File): List<PageElement> = elements.map { e ->
        if (e !is ImageElement) return@map e
        val src = File(dir, e.file)
        if (!src.exists()) return@map e
        val name = "img_${UUID.randomUUID()}.${src.extension}"
        src.copyTo(File(imagesDir, name), overwrite = true)
        ImageElement(name, e.x, e.y, e.width, e.height, e.rotation, e.id)
    }

    private fun deletePack(file: File, dir: File) {
        runCatching { ElementPack.read(file).filterIsInstance<ImageElement>().forEach { File(dir, it.file).delete() } }
        file.delete()
    }

    private fun writeThumb(file: File, elements: List<PageElement>, w: Float, h: Float, maxPx: Int) {
        val pad = 6f
        val scale = maxPx / maxOf(w + 2 * pad, h + 2 * pad, 1f)
        val bmp = Bitmap.createBitmap(((w + 2 * pad) * scale).roundToInt().coerceAtLeast(1), ((h + 2 * pad) * scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.TRANSPARENT)
        val c = Canvas(bmp)
        c.scale(scale, scale)
        c.translate(pad, pad)
        PageRenderer.drawElements(c, elements)
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
    }
}
