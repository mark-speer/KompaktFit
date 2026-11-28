package app.kompaktfit.domain

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

object RunMath {
    private const val EARTH_RADIUS_METERS = 6_371_000.0

    fun distanceMeters(
        startLatitude: Double,
        startLongitude: Double,
        endLatitude: Double,
        endLongitude: Double,
    ): Double {
        val deltaLatitude = Math.toRadians(endLatitude - startLatitude)
        val deltaLongitude = Math.toRadians(endLongitude - startLongitude)
        val latitudeA = Math.toRadians(startLatitude)
        val latitudeB = Math.toRadians(endLatitude)
        val haversine = sin(deltaLatitude / 2).pow(2) +
            cos(latitudeA) * cos(latitudeB) * sin(deltaLongitude / 2).pow(2)
        return 2 * EARTH_RADIUS_METERS * asin(sqrt(haversine))
    }

    fun paceSecondsPerKilometer(distanceMeters: Double, movingMillis: Long): Double? {
        if (distanceMeters <= 0.0 || movingMillis <= 0) return null
        return (movingMillis / 1000.0) / (distanceMeters / 1_000.0)
    }

    fun paceSecondsPerMile(distanceMeters: Double, movingMillis: Long): Double? {
        if (distanceMeters <= 0.0 || movingMillis <= 0) return null
        return (movingMillis / 1000.0) / (distanceMeters / 1_609.344)
    }

    fun paceForUnit(
        distanceMeters: Double,
        movingMillis: Long,
        unitMeters: Double,
    ): Double? {
        if (distanceMeters <= 0.0 || movingMillis <= 0 || unitMeters <= 0.0) return null
        return (movingMillis / 1_000.0) / (distanceMeters / unitMeters)
    }

    fun formatDuration(durationMillis: Long): String {
        val totalSeconds = (durationMillis / 1_000).coerceAtLeast(0)
        val hours = totalSeconds / 3_600
        val minutes = totalSeconds % 3_600 / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%02d:%02d".format(minutes, seconds)
        }
    }

    fun formatPace(secondsPerUnit: Double?): String {
        if (secondsPerUnit == null || !secondsPerUnit.isFinite()) return "--:--"
        val seconds = secondsPerUnit.toLong()
        return "%d:%02d".format(seconds / 60, seconds % 60)
    }
}
