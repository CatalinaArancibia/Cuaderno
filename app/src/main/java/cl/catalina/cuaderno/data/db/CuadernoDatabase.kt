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
    ],
    version = 3,
    exportSchema = true,
)
abstract class CuadernoDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao
    abstract fun pageDao(): PageDao
    abstract fun elementDao(): ElementDao
    abstract fun searchDao(): SearchDao

    companion object {
        const val FILE_NAME = "cuaderno.db"

        fun build(context: Context): CuadernoDatabase =
            Room.databaseBuilder(context, CuadernoDatabase::class.java, FILE_NAME)
                // WAL: las escrituras no bloquean las lecturas y son más resistentes a cierres bruscos.
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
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
    }
}
