package app.kompaktfit.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "runs")
data class RunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAtMillis: Long,
    val finishedAtMillis: Long? = null,
    val state: String,
    val activityType: String = "ROAD_RUN",
    val elapsedMillis: Long = 0,
    val movingMillis: Long = 0,
    val distanceMeters: Double = 0.0,
    val ascentMeters: Double = 0.0,
    val descentMeters: Double = 0.0,
    val averageHeartRate: Int? = null,
    val maxHeartRate: Int? = null,
    val averageCadence: Int? = null,
    val exportDisplayName: String? = null,
    val name: String? = null,
    val notes: String? = null,
)

@Entity(
    tableName = "track_points",
    primaryKeys = ["runId", "sequence"],
    foreignKeys = [
        ForeignKey(
            entity = RunEntity::class,
            parentColumns = ["id"],
            childColumns = ["runId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("runId")],
)
data class TrackPointEntity(
    val runId: Long,
    val sequence: Long,
    val timestampMillis: Long,
    val elapsedMillis: Long,
    val movingMillis: Long,
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double?,
    val distanceMeters: Double,
    val speedMetersPerSecond: Double?,
    val accuracyMeters: Float,
    val heartRateBpm: Int?,
    val cadenceRpm: Int?,
)

@Entity(
    tableName = "manual_laps",
    primaryKeys = ["runId", "lapIndex"],
    foreignKeys = [
        ForeignKey(
            entity = RunEntity::class,
            parentColumns = ["id"],
            childColumns = ["runId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("runId")],
)
data class ManualLapEntity(
    val runId: Long,
    val lapIndex: Int,
    val timestampMillis: Long,
    val elapsedMillis: Long,
    val movingMillis: Long,
    val distanceMeters: Double,
)

data class RunWithPoints(
    val run: RunEntity,
    val points: List<TrackPointEntity>,
    val manualLaps: List<ManualLapEntity> = emptyList(),
)

@Entity(tableName = "offline_map_regions")
data class OfflineMapRegionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val tileSource: String,
    val north: Double,
    val south: Double,
    val west: Double,
    val east: Double,
    val zoomMin: Int,
    val zoomMax: Int,
    val tileCount: Int,
    val createdAtMillis: Long,
    val refreshedAtMillis: Long,
)
