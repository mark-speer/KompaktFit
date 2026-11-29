package app.kompaktfit.fit

import app.kompaktfit.data.RunEntity
import app.kompaktfit.data.TrackPointEntity
import app.kompaktfit.domain.ActivityType
import com.garmin.fit.Decode
import com.garmin.fit.FileIdMesg
import com.garmin.fit.Mesg
import com.garmin.fit.MesgListener
import com.garmin.fit.MesgNum
import com.garmin.fit.RecordMesg
import com.garmin.fit.SessionMesg
import java.io.InputStream
import java.io.IOException

data class ImportedFit(
    val run: RunEntity,
    val points: List<TrackPointEntity>,
)

class FitArchiveReader {
    fun read(input: InputStream, displayName: String): ImportedFit? {
        val legacyCompatibleName = displayName
            .substringBeforeLast('.', displayName)
            .startsWith("KompaktFit", ignoreCase = true)
        if (!legacyCompatibleName) return null
        val decoder = Decode()
        var session: SessionMesg? = null
        var productName: String? = null
        val records = mutableListOf<RecordMesg>()
        val complete = decoder.read(input, object : MesgListener {
            override fun onMesg(mesg: Mesg) {
                when (mesg.num) {
                    MesgNum.FILE_ID -> productName = FileIdMesg(mesg).productName
                    MesgNum.SESSION -> session = SessionMesg(mesg)
                    MesgNum.RECORD -> records += RecordMesg(mesg)
                }
            }
        })
        if (!complete) throw IOException("FIT integrity check failed")
        if (productName != null && !productName.equals(PRODUCT_NAME, ignoreCase = true)) return null
        val activity = session ?: return null
        val recordList = records
            .asSequence()
            .mapNotNull(::toTrackPoint)
            .sortedBy { it.timestampMillis }
            .toList()
        if (recordList.isEmpty()) return null
        val startedAt = activity.startTime?.date?.time
            ?: recordList.first().timestampMillis
        val finishedAt = activity.timestamp?.date?.time
            ?: recordList.last().timestampMillis
        val movingMillis = ((activity.totalTimerTime ?: 0f) * 1_000).toLong()
        val elapsedMillis = ((activity.totalElapsedTime ?: 0f) * 1_000).toLong()
            .takeIf { it > 0L }
            ?: (finishedAt - startedAt).coerceAtLeast(0)
        val points = recordList.mapIndexed { index, point ->
            val estimatedMoving = if (finishedAt > startedAt) {
                (movingMillis * (point.timestampMillis - startedAt).toDouble() /
                    (finishedAt - startedAt)).toLong().coerceAtLeast(0)
            } else {
                0L
            }
            point.copy(
                runId = 0,
                sequence = (index + 1).toLong(),
                elapsedMillis = (point.timestampMillis - startedAt).coerceAtLeast(0),
                movingMillis = estimatedMoving,
            )
        }
        val activityType = matchActivity(activity.sport?.value, activity.subSport?.value)
        return ImportedFit(
            RunEntity(
                startedAtMillis = startedAt,
                finishedAtMillis = finishedAt,
                state = "FINISHED",
                activityType = activityType.name,
                elapsedMillis = elapsedMillis,
                movingMillis = movingMillis,
                distanceMeters = activity.totalDistance?.toDouble() ?: points.last().distanceMeters,
                ascentMeters = activity.totalAscent?.toDouble() ?: 0.0,
                descentMeters = activity.totalDescent?.toDouble() ?: 0.0,
                averageHeartRate = activity.avgHeartRate?.toInt(),
                maxHeartRate = activity.maxHeartRate?.toInt(),
                averageCadence = activity.avgCadence?.toInt(),
                exportDisplayName = displayName,
            ),
            points,
        )
    }

    private fun toTrackPoint(record: RecordMesg): TrackPointEntity? {
        val latitude = record.positionLat?.let { it / SEMICIRCLES_PER_DEGREE } ?: return null
        val longitude = record.positionLong?.let { it / SEMICIRCLES_PER_DEGREE } ?: return null
        return TrackPointEntity(
            runId = 0,
            sequence = 0,
            timestampMillis = record.timestamp?.date?.time ?: return null,
            elapsedMillis = 0,
            movingMillis = 0,
            latitude = latitude,
            longitude = longitude,
            altitudeMeters = record.altitude?.toDouble(),
            distanceMeters = record.distance?.toDouble() ?: 0.0,
            speedMetersPerSecond = record.speed?.toDouble(),
            accuracyMeters = 0f,
            heartRateBpm = record.heartRate?.toInt(),
            cadenceRpm = record.cadence?.toInt(),
        )
    }

    private fun matchActivity(sportValue: Short?, subSportValue: Short?): ActivityType =
        ActivityType.entries.firstOrNull {
            it.fitSport.value == sportValue && it.fitSubSport.value == subSportValue
        } ?: when (sportValue) {
            com.garmin.fit.Sport.CYCLING.value -> ActivityType.ROAD_RIDE
            com.garmin.fit.Sport.WALKING.value -> ActivityType.WALK
            com.garmin.fit.Sport.HIKING.value -> ActivityType.HIKE
            else -> ActivityType.ROAD_RUN
        }

    private companion object {
        const val PRODUCT_NAME = "KompaktFit"
        const val SEMICIRCLES_PER_DEGREE = 11_930_464.711
    }
}
