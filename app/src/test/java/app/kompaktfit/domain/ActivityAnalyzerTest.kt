package app.kompaktfit.domain

import app.kompaktfit.data.RunEntity
import app.kompaktfit.data.TrackPointEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ActivityAnalyzerTest {
    @Test
    fun summarizesPaceElevationSensorsAndGpsQuality() {
        val run = RunEntity(
            id = 1,
            startedAtMillis = 1_000,
            finishedAtMillis = 601_000,
            state = "FINISHED",
            elapsedMillis = 600_000,
            movingMillis = 580_000,
            distanceMeters = 2_000.0,
            ascentMeters = 35.0,
            descentMeters = 10.0,
        )
        val points = listOf(
            point(1, 0.0, 20.0, 140, 170, 5f),
            point(2, 1_000.0, 45.0, 160, 174, 50f),
            point(3, 2_000.0, 30.0, 150, 172, 8f),
        )

        val result = ActivityAnalyzer.analyze(run, points, 1_000.0)

        assertEquals(290.0, result.averagePaceSeconds!!, 0.1)
        assertEquals(20.0, result.minimumElevationMeters!!, 0.1)
        assertEquals(45.0, result.maximumElevationMeters!!, 0.1)
        assertEquals(140, result.minimumHeartRate)
        assertEquals(160, result.maximumHeartRate)
        assertEquals(33, result.poorGpsPointPercent)
        assertEquals(20_000, result.pausedMillis)
        assertEquals(2, result.splits.size)
        assertNotNull(result.paceChart)
    }

    private fun point(
        sequence: Long,
        distance: Double,
        altitude: Double,
        heartRate: Int,
        cadence: Int,
        accuracy: Float,
    ) = TrackPointEntity(
        runId = 1,
        sequence = sequence,
        timestampMillis = 1_000 + (sequence - 1) * 300_000,
        elapsedMillis = (sequence - 1) * 300_000,
        movingMillis = (sequence - 1) * 290_000,
        latitude = 52.0,
        longitude = -1.0 + sequence / 1_000.0,
        altitudeMeters = altitude,
        distanceMeters = distance,
        speedMetersPerSecond = 3.4,
        accuracyMeters = accuracy,
        heartRateBpm = heartRate,
        cadenceRpm = cadence,
    )
}
