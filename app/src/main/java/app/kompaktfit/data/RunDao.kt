package app.kompaktfit.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface RunDao {
    @Insert
    suspend fun insertRun(run: RunEntity): Long

    @Update
    suspend fun updateRun(run: RunEntity)

    @Delete
    suspend fun deleteRun(run: RunEntity)

    @Insert
    suspend fun insertPoint(point: TrackPointEntity)

    @Transaction
    suspend fun restoreRun(run: RunEntity, points: List<TrackPointEntity>) {
        val runId = insertRun(run)
        points.forEach { insertPoint(it.copy(runId = runId)) }
    }

    @Query("SELECT * FROM runs WHERE state != 'FINISHED' ORDER BY startedAtMillis DESC LIMIT 1")
    suspend fun activeRun(): RunEntity?

    @Query("SELECT * FROM runs WHERE id = :runId")
    suspend fun run(runId: Long): RunEntity?

    @Query("SELECT * FROM runs WHERE startedAtMillis = :startedAtMillis LIMIT 1")
    suspend fun runAtStartTime(startedAtMillis: Long): RunEntity?

    @Query("SELECT COUNT(*) FROM runs WHERE state = 'FINISHED'")
    suspend fun finishedRunCount(): Int

    @Insert
    suspend fun insertManualLap(lap: ManualLapEntity)

    @Query("SELECT * FROM manual_laps WHERE runId = :runId ORDER BY lapIndex")
    suspend fun manualLaps(runId: Long): List<ManualLapEntity>

    @Query("SELECT * FROM runs WHERE state = 'FINISHED' ORDER BY finishedAtMillis DESC")
    fun finishedRuns(): Flow<List<RunEntity>>

    @Query("SELECT * FROM runs WHERE state = 'FINISHED' ORDER BY startedAtMillis")
    suspend fun completedRuns(): List<RunEntity>

    @Query("SELECT * FROM track_points WHERE runId = :runId ORDER BY sequence")
    suspend fun points(runId: Long): List<TrackPointEntity>

    @Query(
        """
        SELECT *
        FROM track_points
        WHERE runId = :runId
          AND (
            sequence = (SELECT MIN(sequence) FROM track_points WHERE runId = :runId)
            OR sequence = (SELECT MAX(sequence) FROM track_points WHERE runId = :runId)
            OR sequence % MAX(1, ((SELECT COUNT(*) FROM track_points WHERE runId = :runId) / :maxPoints)) = 0
          )
        ORDER BY sequence
        """,
    )
    suspend fun previewPoints(runId: Long, maxPoints: Int = 80): List<TrackPointEntity>

    @Query("DELETE FROM track_points WHERE runId = :runId")
    suspend fun deletePoints(runId: Long)

    @Transaction
    suspend fun runWithPoints(runId: Long): RunWithPoints? {
        val run = run(runId) ?: return null
        return RunWithPoints(run, points(runId), manualLaps(runId))
    }

}
