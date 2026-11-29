package app.kompaktfit.fit

import app.kompaktfit.data.TrackPointEntity
import app.kompaktfit.data.ManualLapEntity

data class RunSplit(
    val startTimestampMillis: Long,
    val endTimestampMillis: Long,
    val elapsedMillis: Long,
    val movingMillis: Long,
    val distanceMeters: Double,
    val startLatitude: Double,
    val startLongitude: Double,
    val endLatitude: Double,
    val endLongitude: Double,
    val maxSpeedMetersPerSecond: Double?,
    val averageHeartRate: Int?,
    val maxHeartRate: Int?,
    val averageCadence: Int?,
    val maxCadence: Int?,
)

object SplitCalculator {
    fun calculateManual(
        points: List<TrackPointEntity>,
        laps: List<ManualLapEntity>,
    ): List<RunSplit> {
        if (points.isEmpty() || laps.isEmpty()) return emptyList()
        val result = mutableListOf<RunSplit>()
        var sectionStart = points.first()
        var startIndex = 0
        var startDistance = 0.0
        laps.plus(
            ManualLapEntity(
                runId = points.first().runId,
                lapIndex = laps.size + 1,
                timestampMillis = points.last().timestampMillis,
                elapsedMillis = points.last().elapsedMillis,
                movingMillis = points.last().movingMillis,
                distanceMeters = points.last().distanceMeters,
            ),
        ).forEach { marker ->
            val endIndex = points.indexOfLast { it.timestampMillis <= marker.timestampMillis }
                .coerceAtLeast(startIndex)
            if (endIndex < startIndex) return@forEach
            val end = points[endIndex]
            val section = points.subList(startIndex, endIndex + 1)
            val heartRates = section.mapNotNull { it.heartRateBpm }
            val cadences = section.mapNotNull { it.cadenceRpm }
            result += RunSplit(
                startTimestampMillis = sectionStart.timestampMillis,
                endTimestampMillis = marker.timestampMillis,
                elapsedMillis = marker.elapsedMillis - sectionStart.elapsedMillis,
                movingMillis = marker.movingMillis - sectionStart.movingMillis,
                distanceMeters = marker.distanceMeters - startDistance,
                startLatitude = sectionStart.latitude,
                startLongitude = sectionStart.longitude,
                endLatitude = end.latitude,
                endLongitude = end.longitude,
                maxSpeedMetersPerSecond = section.mapNotNull { it.speedMetersPerSecond }.maxOrNull(),
                averageHeartRate = heartRates.average().takeIf { it.isFinite() }?.toInt(),
                maxHeartRate = heartRates.maxOrNull(),
                averageCadence = cadences.average().takeIf { it.isFinite() }?.toInt(),
                maxCadence = cadences.maxOrNull(),
            )
            sectionStart = end
            startIndex = endIndex
            startDistance = marker.distanceMeters
        }
        return result
    }

    fun calculate(points: List<TrackPointEntity>, splitDistanceMeters: Double = 1_000.0): List<RunSplit> {
        if (points.isEmpty()) return emptyList()
        val result = mutableListOf<RunSplit>()
        var start = points.first()
        var startDistance = 0.0
        var nextBoundary = splitDistanceMeters
        for (index in points.indices) {
            val point = points[index]
            val reachedBoundary = point.distanceMeters >= nextBoundary
            val isLastPoint = index == points.lastIndex
            if (reachedBoundary || isLastPoint) {
                val section = points
                    .subList(points.indexOf(start), index + 1)
                    .ifEmpty { listOf(point) }
                val heartRates = section.mapNotNull { it.heartRateBpm }
                val cadences = section.mapNotNull { it.cadenceRpm }
                result += RunSplit(
                    startTimestampMillis = start.timestampMillis,
                    endTimestampMillis = point.timestampMillis,
                    elapsedMillis = (point.timestampMillis - start.timestampMillis).coerceAtLeast(0),
                    movingMillis = (point.movingMillis - start.movingMillis).coerceAtLeast(0),
                    distanceMeters = point.distanceMeters - startDistance,
                    startLatitude = start.latitude,
                    startLongitude = start.longitude,
                    endLatitude = point.latitude,
                    endLongitude = point.longitude,
                    maxSpeedMetersPerSecond = section.mapNotNull { it.speedMetersPerSecond }.maxOrNull(),
                    averageHeartRate = heartRates.average().takeIf { it.isFinite() }?.toInt(),
                    maxHeartRate = heartRates.maxOrNull(),
                    averageCadence = cadences.average().takeIf { it.isFinite() }?.toInt(),
                    maxCadence = cadences.maxOrNull(),
                )
                start = point
                startDistance = point.distanceMeters
                while (nextBoundary <= point.distanceMeters) nextBoundary += splitDistanceMeters
            }
        }
        return result
    }
}
