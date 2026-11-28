package app.kompaktfit.fit

import app.kompaktfit.data.TrackPointEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class SplitCalculatorTest {
    @Test
    fun groupsFullKilometersAndLeavesFinalPartialSplit() {
        val points = listOf(
            point(1, 0.0, 0),
            point(2, 1_000.0, 300_000),
            point(3, 1_550.0, 470_000),
        )

        val splits = SplitCalculator.calculate(points)

        assertEquals(2, splits.size)
        assertEquals(1_000.0, splits[0].distanceMeters, 0.001)
        assertEquals(550.0, splits[1].distanceMeters, 0.001)
    }

    private fun point(sequence: Long, distance: Double, elapsed: Long) = TrackPointEntity(
        runId = 1,
        sequence = sequence,
        timestampMillis = 1_700_000_000_000 + elapsed,
        elapsedMillis = elapsed,
        movingMillis = elapsed,
        latitude = 52.0,
        longitude = -1.0,
        altitudeMeters = null,
        distanceMeters = distance,
        speedMetersPerSecond = 3.3,
        accuracyMeters = 5f,
        heartRateBpm = 140,
        cadenceRpm = 170,
    )
}
