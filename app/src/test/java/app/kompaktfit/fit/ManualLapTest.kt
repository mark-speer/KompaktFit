package app.kompaktfit.fit

import app.kompaktfit.data.ManualLapEntity
import app.kompaktfit.data.TrackPointEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class ManualLapTest {
    @Test
    fun manualMarkerCreatesLapAndRemainingActivitySegment() {
        val points = listOf(
            point(1, 0, 0.0),
            point(2, 60_000, 1_000.0),
            point(3, 120_000, 2_000.0),
        )
        val marker = ManualLapEntity(
            runId = 1,
            lapIndex = 1,
            timestampMillis = 61_000,
            elapsedMillis = 61_000,
            movingMillis = 61_000,
            distanceMeters = 1_000.0,
        )

        val laps = SplitCalculator.calculateManual(points, listOf(marker))

        assertEquals(2, laps.size)
        assertEquals(1_000.0, laps[0].distanceMeters, 0.1)
        assertEquals(1_000.0, laps[1].distanceMeters, 0.1)
    }

    private fun point(sequence: Long, elapsed: Long, distance: Double) = TrackPointEntity(
        runId = 1,
        sequence = sequence,
        timestampMillis = 1_000 + elapsed,
        elapsedMillis = elapsed,
        movingMillis = elapsed,
        latitude = 52.0,
        longitude = -1.0,
        altitudeMeters = null,
        distanceMeters = distance,
        speedMetersPerSecond = 3.0,
        accuracyMeters = 5f,
        heartRateBpm = null,
        cadenceRpm = null,
    )
}
