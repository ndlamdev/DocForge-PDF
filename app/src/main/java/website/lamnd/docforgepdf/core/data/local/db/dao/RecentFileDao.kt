package website.lamnd.docforgepdf.core.data.local.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import website.lamnd.docforgepdf.core.data.local.db.entity.RecentFileEntity

@Dao
interface RecentFileDao {
    @Query("SELECT * FROM recent_files ORDER BY lastOpenedTimestamp DESC")
    fun getAllRecentFiles(): Flow<List<RecentFileEntity>>

    @Query("SELECT * FROM recent_files WHERE isFavorite = 1 ORDER BY lastOpenedTimestamp DESC")
    fun getFavoriteFiles(): Flow<List<RecentFileEntity>>

    @Query("SELECT * FROM recent_files WHERE fileUri = :uri LIMIT 1")
    suspend fun getRecentFileByUri(uri: String): RecentFileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecentFile(file: RecentFileEntity): Long

    @Update
    suspend fun updateRecentFile(file: RecentFileEntity)

    @Delete
    suspend fun deleteRecentFile(file: RecentFileEntity)

    @Query("DELETE FROM recent_files WHERE fileUri = :uri")
    suspend fun deleteRecentFileByUri(uri: String)

    @Query("DELETE FROM recent_files")
    suspend fun clearAll()
}
