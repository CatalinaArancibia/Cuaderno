package cl.catalina.cuaderno.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * Tablas de la base de datos (Room genera el SQL a partir de estas clases).
 *
 *   categories ──< notebooks ──< pages ──< elements
 *
 * Las flechas son claves foráneas: borrar un cuaderno borra en cascada sus páginas y
 * elementos; borrar una categoría deja sus cuadernos "sin categoría" (no se pierden).
 */

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val position: Int,
    val collapsed: Boolean = false,
    /** Reservado para las subcarpetas de la Fase 16. */
    val parentId: Long? = null,
)

@Entity(
    tableName = "notebooks",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("categoryId")],
)
data class NotebookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val categoryId: Long?,
    val position: Int,
    /** "COLOR" (color + patrón dibujado en código) o "IMAGE" (imagen propia). */
    val coverKind: String,
    val coverColor: Int,
    val coverPattern: String,
    /** Nombre del archivo en files/covers/ (solo si coverKind = IMAGE). */
    val coverImage: String?,
    /** Tipo y color de hoja por defecto (los tipos llegan en la Fase 5). */
    val paperType: String,
    val paperColor: String,
    /** Nombre del PDF de origen en files/pdfs/ (Fase 9). */
    val sourcePdf: String? = null,
    /** "VERTICAL" o "HORIZONTAL" (Fase 15). */
    val pageDirection: String = "VERTICAL",
    val lastPageIndex: Int = 0,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "pages",
    foreignKeys = [
        ForeignKey(
            entity = NotebookEntity::class,
            parentColumns = ["id"],
            childColumns = ["notebookId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("notebookId")],
)
data class PageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val notebookId: Long,
    val position: Int,
    /** null = usa el tipo de hoja por defecto del cuaderno. */
    val paperType: String? = null,
    val paperColor: String? = null,
    /** Página del PDF de origen que va de fondo (Fase 9); null = hoja normal. */
    val pdfPageIndex: Int? = null,
    /** Marcador opcional (Fase 11). */
    val bookmarkName: String? = null,
    val bookmarkColor: Int? = null,
    val updatedAt: Long = 0,
)

/**
 * Un elemento de una página (por ahora solo trazos). [data] lleva el contenido codificado en
 * binario por [cl.catalina.cuaderno.data.ElementCodec]; [type] indica cómo leerlo.
 * El id no es autogenerado: lo crea la app (ver Ids) y su orden es el orden de dibujo.
 */
@Entity(
    tableName = "elements",
    foreignKeys = [
        ForeignKey(
            entity = PageEntity::class,
            parentColumns = ["id"],
            childColumns = ["pageId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("pageId")],
)
class ElementEntity(
    @PrimaryKey val id: Long,
    val pageId: Long,
    val type: String,
    val data: ByteArray,
)
