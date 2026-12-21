package website.lamnd.docforgepdf.core.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import website.lamnd.docforgepdf.core.data.local.db.dao.RecentFileDao
import website.lamnd.docforgepdf.core.data.local.db.entity.RecentFileEntity

@Database(
    entities = [RecentFileEntity::class],
    version = 1,
    exportSchema = false
)
abstract class DocForgeDatabase : RoomDatabase() {

    abstract fun recentFileDao(): RecentFileDao

    companion object {
        @Volatile
        private var INSTANCE: DocForgeDatabase? = null

        fun getInstance(context: Context): DocForgeDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    DocForgeDatabase::class.java,
                    "doc_forge_database"
                ).fallbackToDestructiveMigration(true).build()
                INSTANCE = instance
                instance
            }
        }
    }
}
