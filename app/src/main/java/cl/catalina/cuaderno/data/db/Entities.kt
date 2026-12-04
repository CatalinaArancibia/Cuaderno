package cl.catalina.cuaderno.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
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
    /** Dirección de páginas (Fase 15): "HORIZONTAL" = pasar hojas hacia el lado; "VERTICAL" = hacia arriba. */
    val pageDirection: String = "HORIZONTAL",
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
    /**
     * Tamaño de la página en puntos (v3). Las hojas normales son A4 (595 × 842); las páginas de un
     * PDF conservan el tamaño de su página del PDF (p. ej., una diapositiva horizontal).
     */
    @ColumnInfo(defaultValue = "595.0") val width: Float = PAGE_A4_WIDTH,
    @ColumnInfo(defaultValue = "842.0") val height: Float = PAGE_A4_HEIGHT,
    /** Marcador opcional (Fase 11). */
    val bookmarkName: String? = null,
    val bookmarkColor: Int? = null,
    val updatedAt: Long = 0,
    /**
     * Agenda (v5): fecha de la página en días desde 1970-01-01 (LocalDate.toEpochDay).
     * Diaria = ese día; semanal = su lunes; mensual = día 1; índice anual = 1 de enero.
     * null = página sin fecha.
     */
    val agendaDate: Long? = null,
    /** Agenda (v5): color de acento del mes (ARGB); 0 = sin acento. */
    @ColumnInfo(defaultValue = "0") val agendaAccent: Int = 0,
)

const val PAGE_A4_WIDTH = 595f
const val PAGE_A4_HEIGHT = 842f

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

/**
 * Índice de búsqueda de una página (Fase 8): el texto reconocido de la escritura a mano y de los
 * bloques de texto, con el rectángulo de cada línea para resaltarla al abrir un resultado.
 */
@Entity(
    tableName = "page_index",
    foreignKeys = [
        ForeignKey(
            entity = PageEntity::class,
            parentColumns = ["id"],
            childColumns = ["pageId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
class PageIndexEntity(
    @PrimaryKey val pageId: Long,
    /** El updatedAt de la página cuando se indexó (si la página cambia después, se reindexa). */
    val indexedAt: Long,
    /** ¿Se reconoció la escritura? (false si aún no estaba el modelo de ML Kit). */
    val withHandwriting: Boolean,
    /** ¿La página tiene trazos de tinta? (para reindexarla cuando llegue el modelo). */
    val hasInk: Boolean,
    /** Texto para mostrar en los resultados (una línea por renglón). */
    val text: String,
    /** Renglones con su rectángulo (formato binario de IndexCodec). */
    val regions: ByteArray,
)

/**
 * Tabla de búsqueda de texto completo (FTS4 de SQLite). rowid = id de la página.
 * Guarda el texto "normalizado" (minúsculas, sin tildes) para que "camion" encuentre "Camión".
 */
@Fts4
@Entity(tableName = "page_text_fts")
class PageTextFts(
    @PrimaryKey @ColumnInfo(name = "rowid") val rowId: Long,
    val normalized: String,
)

/**
 * Esquema del cuaderno (Fase 16): títulos jerárquicos (nivel 1 a 3) enlazados a una página.
 * Si se borra la página o el cuaderno, sus títulos se borran solos.
 */
@Entity(
    tableName = "outline",
    foreignKeys = [
        ForeignKey(entity = NotebookEntity::class, parentColumns = ["id"], childColumns = ["notebookId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = PageEntity::class, parentColumns = ["id"], childColumns = ["pageId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("notebookId"), Index("pageId")],
)
data class OutlineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val notebookId: Long,
    val pageId: Long,
    val title: String,
    /** 1, 2 o 3. */
    val level: Int,
    val position: Int,
)

/**
 * Sticker propio (Fase 17): elementos guardados en files/stickers/[file] y su miniatura [thumb].
 */
@Entity(tableName = "stickers")
data class StickerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val file: String,
    val thumb: String,
    val favorite: Boolean = false,
    val createdAt: Long,
)

/**
 * Plantilla propia (Fase 17): hoja + elementos de una página, guardados en files/templates/[file].
 */
@Entity(tableName = "templates")
data class TemplateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val paperType: String,
    val paperColor: String,
    val width: Float,
    val height: Float,
    val file: String,
    val thumb: String,
    val createdAt: Long,
)

/**
 * Grabación de audio de un cuaderno (Fase 19). [startedAt] es la hora (ms desde 1970) en que
 * empezó: los trazos hechos mientras grababa se sincronizan comparando su hora con esta.
 */
@Entity(
    tableName = "recordings",
    foreignKeys = [
        ForeignKey(entity = NotebookEntity::class, parentColumns = ["id"], childColumns = ["notebookId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("notebookId")],
)
data class RecordingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val notebookId: Long,
    val file: String,
    val startedAt: Long,
    val durationMs: Long,
)
