package app.kompaktfit.analytics

import app.kompaktfit.data.RunEntity
import app.kompaktfit.data.TrackPointEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.util.TimeZone

class HistoryAnalyticsTest {
    @Test
    fun summarizesPeriodsAndDetectsActivityRecords() {
        val now = 1_700_000_000_000
        val run = RunEntity(
            id = 1,
            startedAtMillis = now - 60_000,
            finishedAtMillis = now,
            state = "FINISHED",
            movingMillis = 60_000,
            elapsedMillis = 60_000,
            distanceMeters = 1_200.0,
            ascentMeters = 25.0,
        )
        val points = listOf(
            point(1, now - 60_000, 0.0, 0),
            point(2, now - 30_000, 1_000.0, 30_000),
            point(3, now, 1_200.0, 60_000),
        )

        val result = HistoryAnalytics.dashboard(
            listOf(RunAnalysisInput(run, points)),
            now,
            TimeZone.getTimeZone("UTC"),
        )

        assertEquals(1, result.allTime.activityCount)
        assertEquals(1_200.0, result.allTime.distanceMeters, 0.1)
        assertEquals(25.0, result.allTime.elevationGainMeters, 0.1)
        assertEquals(4, result.records.size)
        assertNotNull(result.records.firstOrNull { it.label == "Fastest 1 km" })
    }

    private fun point(
        sequence: Long,
        timestamp: Long,
        distance: Double,
        moving: Long,
    ) = TrackPointEntity(
        runId = 1,
        sequence = sequence,
        timestampMillis = timestamp,
        elapsedMillis = timestamp - 1_699_999_940_000,
        movingMillis = moving,
        latitude = 52.0,
        longitude = -1.0,
        altitudeMeters = 20.0,
        distanceMeters = distance,
        speedMetersPerSecond = 4.0,
        accuracyMeters = 5f,
        heartRateBpm = null,
        cadenceRpm = null,
    )
}
