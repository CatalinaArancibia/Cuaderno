package cl.catalina.cuaderno.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * La base de datos de la app (un archivo SQLite en el almacenamiento interno).
 *
 * IMPORTANTE para las próximas fases: cada cambio de tablas sube [version] y debe ir con una
 * Migration que convierta los datos existentes. Nunca se usa "fallbackToDestructiveMigration",
 * que borraría los cuadernos. Los esquemas exportados quedan en app/schemas/.
 */
@Database(
    entities = [
        CategoryEntity::class, NotebookEntity::class, PageEntity::class, ElementEntity::class,
        PageIndexEntity::class, PageTextFts::class,
        OutlineEntity::class, StickerEntity::class, TemplateEntity::class, RecordingEntity::class,
    ],
    version = CuadernoDatabase.VERSION,
    exportSchema = true,
)
abstract class CuadernoDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao
    abstract fun pageDao(): PageDao
    abstract fun elementDao(): ElementDao
    abstract fun searchDao(): SearchDao
    abstract fun extrasDao(): ExtrasDao

    companion object {
        const val FILE_NAME = "cuaderno.db"
        /** Versión del esquema (súbela junto con una Migration nueva). */
        const val VERSION = 5

        fun build(context: Context): CuadernoDatabase =
            Room.databaseBuilder(context, CuadernoDatabase::class.java, FILE_NAME)
                // WAL: las escrituras no bloquean las lecturas y son más resistentes a cierres bruscos.
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                .build()

        /** v1 → v2 (Fase 8): tablas del índice de búsqueda. No toca los datos existentes. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Copiado del esquema que genera Room (app/schemas/.../2.json), para que coincida exacto.
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `page_index` (`pageId` INTEGER NOT NULL, `indexedAt` INTEGER NOT NULL, " +
                        "`withHandwriting` INTEGER NOT NULL, `hasInk` INTEGER NOT NULL, `text` TEXT NOT NULL, " +
                        "`regions` BLOB NOT NULL, PRIMARY KEY(`pageId`), FOREIGN KEY(`pageId`) REFERENCES `pages`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE )",
                )
                db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS `page_text_fts` USING FTS4(`normalized` TEXT NOT NULL)")
            }
        }

        /**
         * v2 → v3 (Fase 9): ancho y alto de cada página. Las páginas existentes quedan en A4,
         * que es lo que medían hasta ahora. No toca ningún trazo.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `pages` ADD COLUMN `width` REAL NOT NULL DEFAULT 595.0")
                db.execSQL("ALTER TABLE `pages` ADD COLUMN `height` REAL NOT NULL DEFAULT 842.0")
            }
        }

        /**
         * v3 → v4 (Fases 15–19): tablas del esquema del cuaderno, stickers, plantillas y grabaciones.
         * Además, los cuadernos existentes quedan con dirección de páginas HORIZONTAL (la que usaban;
         * antes el valor por defecto era VERTICAL, pero no se usaba).
         */
        /** v4 → v5 (agenda): fecha y acento de color de las páginas de agenda. No toca los datos. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `pages` ADD COLUMN `agendaDate` INTEGER")
                db.execSQL("ALTER TABLE `pages` ADD COLUMN `agendaAccent` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // SQL copiado de app/schemas/.../4.json para que coincida exacto con lo que espera Room.
                SCHEMA_4_SQL.forEach(db::execSQL)
                db.execSQL("UPDATE notebooks SET pageDirection = 'HORIZONTAL'")
                // Reindexar todo una vez: ahora el índice incluye el texto de imágenes y PDFs escaneados (OCR).
                db.execSQL("UPDATE page_index SET indexedAt = 0")
            }
        }

        private val SCHEMA_4_SQL = listOf<String>(
            "CREATE TABLE IF NOT EXISTS `outline` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `notebookId` INTEGER NOT NULL, `pageId` INTEGER NOT NULL, `title` TEXT NOT NULL, `level` INTEGER NOT NULL, `position` INTEGER NOT NULL, FOREIGN KEY(`notebookId`) REFERENCES `notebooks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`pageId`) REFERENCES `pages`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_outline_notebookId` ON `outline` (`notebookId`)",
            "CREATE INDEX IF NOT EXISTS `index_outline_pageId` ON `outline` (`pageId`)",
            "CREATE TABLE IF NOT EXISTS `stickers` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `file` TEXT NOT NULL, `thumb` TEXT NOT NULL, `favorite` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS `templates` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `paperType` TEXT NOT NULL, `paperColor` TEXT NOT NULL, `width` REAL NOT NULL, `height` REAL NOT NULL, `file` TEXT NOT NULL, `thumb` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS `recordings` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `notebookId` INTEGER NOT NULL, `file` TEXT NOT NULL, `startedAt` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, FOREIGN KEY(`notebookId`) REFERENCES `notebooks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_recordings_notebookId` ON `recordings` (`notebookId`)",
        )
    }
}
