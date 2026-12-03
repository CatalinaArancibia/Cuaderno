package cl.catalina.cuaderno.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * La base de datos de la app (un archivo SQLite en el almacenamiento interno).
 *
 * IMPORTANTE para las próximas fases: cada cambio de tablas sube [version] y debe ir con una
 * Migration que convierta los datos existentes. Nunca se usa "fallbackToDestructiveMigration",
 * que borraría los cuadernos. Los esquemas exportados quedan en app/schemas/.
 */
@Database(
    entities = [CategoryEntity::class, NotebookEntity::class, PageEntity::class, ElementEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class CuadernoDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao
    abstract fun pageDao(): PageDao
    abstract fun elementDao(): ElementDao

    companion object {
        const val FILE_NAME = "cuaderno.db"

        fun build(context: Context): CuadernoDatabase =
            Room.databaseBuilder(context, CuadernoDatabase::class.java, FILE_NAME)
                // WAL: las escrituras no bloquean las lecturas y son más resistentes a cierres bruscos.
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .build()
    }
}
