package app.kompaktfit.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface OfflineMapDao {
    @Insert
    suspend fun insert(region: OfflineMapRegionEntity): Long

    @Update
    suspend fun update(region: OfflineMapRegionEntity)

    @Delete
    suspend fun delete(region: OfflineMapRegionEntity)

    @Query("SELECT * FROM offline_map_regions ORDER BY refreshedAtMillis DESC")
    fun regions(): Flow<List<OfflineMapRegionEntity>>

    @Query("SELECT * FROM offline_map_regions ORDER BY refreshedAtMillis DESC")
    suspend fun all(): List<OfflineMapRegionEntity>

    @Query("SELECT * FROM offline_map_regions WHERE id = :id")
    suspend fun region(id: Long): OfflineMapRegionEntity?
}
