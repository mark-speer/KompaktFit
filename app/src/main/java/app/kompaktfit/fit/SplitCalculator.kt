package app.kompaktfit.fit

import app.kompaktfit.data.TrackPointEntity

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
